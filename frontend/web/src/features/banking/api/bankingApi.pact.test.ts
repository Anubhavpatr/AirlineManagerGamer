// @vitest-environment node
import { MatchersV3 } from "@pact-foundation/pact";
import { describe, expect, it } from "vitest";
import {
  authHeaders,
  JSON_HEADERS,
  playerState,
  problem,
  PROBLEM_HEADERS,
  useMockServer,
  webPact
} from "../../../shared/testing/pact/webPact";
import {
  BANKING_ERRORS,
  extendLoan,
  getLoan,
  getLoanQuote,
  getMarketQuote,
  getRating,
  listBanks,
  listLoans,
  repayAll,
  repayLoan,
  shortenLoan,
  takeLoan,
  takeMarketLoan
} from "./bankingApi";

/**
 * Consumer pact `web` -> `banking-service` (ADR 0034): the Bank page. Banks (`unlockResearchId`
 * null for the starter bank), a quote, taking a loan, the loan list and detail, repayments and
 * shortening, with each error code the page maps to words where the endpoint can answer it.
 * Round 10 (Part 2): extending a loan's term, `POST /api/banking/loans/{loanId}/extend`, with its four
 * error codes, through the real `extendLoan` of `bankingApi.ts` (feature/staff-ui; the round 10
 * integrator replaced the Pact agent's local stand-in with it, the interactions are unchanged).
 * Round 12 (brief M-d, M-e web row): the rating (pending null and set, judgements with and without
 * an actual), the market quote, market loans with each code the page maps, and the loans' `kind` and
 * `forecast` (unjudged and judged), one frozen provider state per variant.
 */
const { boolean, eachLike, integer, regex, string } = MatchersV3;
const pact = webPact("banking-service");

const LOAN_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e44";
const REQUEST_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e55";
const STATUS = regex("PENDING_DISBURSEMENT|ACTIVE|CLOSED|DEFAULTED", "ACTIVE");
const INSTANT = regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z", "2026-12-11T10:00:00Z");

const bank = (unlockResearchId: unknown) => ({
  bankId: string("HARBOUR"),
  name: string("Harbour Bank"),
  unlocked: boolean(false),
  unlockResearchId,
  maxOutstanding: integer(8000000),
  availableToBorrow: integer(0),
  termsWeeks: eachLike(integer(26), 1),
  rate: { currentBp: integer(900), minBp: integer(600), maxBp: integer(1300), last7DaysBp: eachLike(integer(900), 1) }
});
const loanSummary = {
  loanId: string(LOAN_ID),
  bankId: string("MINIBANK"),
  status: STATUS,
  principal: integer(100000),
  annualRateBp: integer(1080),
  charges: integer(1661),
  total: integer(101661),
  weeklyPayment: integer(12708),
  termWeeks: integer(8),
  remaining: integer(101661),
  weeksLeft: integer(8),
  consecutiveMisses: integer(0),
  paymentPending: boolean(false)
};
const loanDetail = {
  ...loanSummary,
  installments: eachLike(
    { installment: integer(1), amount: integer(12708), status: string("PAID"), penalty: integer(0), dueAt: INSTANT, requestedAt: INSTANT, resolvedAt: INSTANT },
    1
  )
};

function interaction(state: string, description: string, method: string, path: string, body?: unknown, query?: Record<string, string>) {
  return pact
    .addInteraction()
    .given(playerState(state))
    .uponReceiving(description)
    .withRequest(method, path, (b) => {
      if (query) b.query(query);
      b.headers(authHeaders(body !== undefined));
      if (body !== undefined) b.jsonBody(body);
    });
}

async function expectError(call: () => Promise<unknown>, status: number, code: string) {
  await expect(call()).rejects.toMatchObject({ status, code });
}

describe("web -> banking-service", () => {
  it("GET banks", async () => {
    await interaction("sees a locked bank", "GET /api/banking/banks", "GET", "/api/banking/banks")
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(eachLike(bank(string("GEN-BANK-1")), 1)))
      .executeTest(async (server) => {
        useMockServer(server);
        const [harbour] = await listBanks();
        expect(harbour).toMatchObject({ bankId: "HARBOUR", unlocked: false, unlockResearchId: "GEN-BANK-1", termsWeeks: [26] });
        expect(harbour.rate.last7DaysBp).toEqual([900]);
      });
  });

  it("GET banks: unlockResearchId null", async () => {
    await interaction("sees the starter bank", "GET /api/banking/banks: unlockResearchId null", "GET", "/api/banking/banks")
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody(eachLike({ ...bank(null), bankId: string("MINIBANK"), unlocked: boolean(true) }, 1))
      )
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await listBanks())[0].unlockResearchId).toBeNull();
      });
  });

  const quoteQuery = { bankId: "MINIBANK", principal: "100000", termWeeks: "8" };
  it("GET quote", async () => {
    await interaction("can borrow from MINIBANK", "GET /api/banking/quote", "GET", "/api/banking/quote", undefined, quoteQuery)
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody({ annualRateBp: integer(1080), charges: integer(1661), total: integer(101661), weeklyPayment: integer(12708) })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const quote = await getLoanQuote({ bankId: "MINIBANK", principal: 100000, termWeeks: 8 });
        expect(quote).toEqual({ annualRateBp: 1080, charges: 1661, total: 101661, weeklyPayment: 12708 });
      });
  });

  it("GET quote: banking.invalid_term", async () => {
    await interaction("can borrow from MINIBANK", "GET /api/banking/quote: banking.invalid_term", "GET", "/api/banking/quote", undefined, {
      ...quoteQuery,
      termWeeks: "5"
    })
      .willRespondWith(400, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(BANKING_ERRORS.invalidTerm)))
      .executeTest(async (server) => {
        useMockServer(server);
        await expectError(() => getLoanQuote({ bankId: "MINIBANK", principal: 100000, termWeeks: 5 }), 400, BANKING_ERRORS.invalidTerm);
      });
  });

  it("POST loans", async () => {
    const request = { bankId: "MINIBANK", principal: 100000, termWeeks: 8 };
    await interaction("can borrow from MINIBANK", "POST /api/banking/loans", "POST", "/api/banking/loans", request)
      .willRespondWith(202, (b) =>
        b.headers(JSON_HEADERS).jsonBody({
          loanId: string(LOAN_ID),
          status: regex("PENDING_DISBURSEMENT|ACTIVE|CLOSED|DEFAULTED", "PENDING_DISBURSEMENT"),
          principal: integer(100000),
          annualRateBp: integer(1080),
          charges: integer(1661),
          total: integer(101661),
          weeklyPayment: integer(12708)
        })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const accepted = await takeLoan(request);
        expect(accepted).toMatchObject({ loanId: LOAN_ID, status: "PENDING_DISBURSEMENT", total: 101661 });
      });
  });

  const takeErrors = [
    { code: BANKING_ERRORS.bankLocked, status: 409, bankId: "HARBOUR", principal: 100000, termWeeks: 8 },
    { code: BANKING_ERRORS.amountOverLimit, status: 409, bankId: "MINIBANK", principal: 9000000, termWeeks: 8 },
    { code: BANKING_ERRORS.invalidTerm, status: 400, bankId: "MINIBANK", principal: 100000, termWeeks: 5 },
    { code: BANKING_ERRORS.invalidAmount, status: 400, bankId: "MINIBANK", principal: 1, termWeeks: 8 },
    { code: BANKING_ERRORS.defaulted, status: 409, bankId: "MINIBANK", principal: 100000, termWeeks: 9 }
  ];
  for (const e of takeErrors) {
    it(`POST loans: ${e.code}`, async () => {
      const request = { bankId: e.bankId, principal: e.principal, termWeeks: e.termWeeks };
      await interaction("is refused a loan", `POST /api/banking/loans: ${e.code}`, "POST", "/api/banking/loans", request)
        .willRespondWith(e.status, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(e.code)))
        .executeTest(async (server) => {
          useMockServer(server);
          await expectError(() => takeLoan(request), e.status, e.code);
        });
    });
  }

  it("GET loans", async () => {
    await interaction("has an active loan", "GET /api/banking/loans", "GET", "/api/banking/loans")
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(eachLike(loanSummary, 1)))
      .executeTest(async (server) => {
        useMockServer(server);
        const [loan] = await listLoans();
        expect(loan).toMatchObject({ loanId: LOAN_ID, status: "ACTIVE", remaining: 101661, weeksLeft: 8, paymentPending: false });
      });
  });

  it("GET loan", async () => {
    await interaction("has an active loan", "GET /api/banking/loans/{loanId}", "GET", `/api/banking/loans/${LOAN_ID}`)
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(loanDetail))
      .executeTest(async (server) => {
        useMockServer(server);
        const loan = await getLoan(LOAN_ID);
        expect(loan.installments?.[0]).toMatchObject({ installment: 1, status: "PAID", penalty: 0 });
      });
  });

  it("GET loan: banking.loan_not_found", async () => {
    await interaction("has an active loan", "GET /api/banking/loans/{loanId}: banking.loan_not_found", "GET", "/api/banking/loans/not-a-loan")
      .willRespondWith(404, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(BANKING_ERRORS.loanNotFound)))
      .executeTest(async (server) => {
        useMockServer(server);
        await expectError(() => getLoan("not-a-loan"), 404, BANKING_ERRORS.loanNotFound);
      });
  });

  const repaymentAccepted = { loanId: string(LOAN_ID), requestId: string(REQUEST_ID) };
  it("POST repayments", async () => {
    await interaction("has an active loan", "POST /api/banking/loans/{loanId}/repayments", "POST", `/api/banking/loans/${LOAN_ID}/repayments`, { amount: 5000 })
      .willRespondWith(202, (b) => b.headers(JSON_HEADERS).jsonBody(repaymentAccepted))
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await repayLoan(LOAN_ID, 5000)).toEqual({ loanId: LOAN_ID, requestId: REQUEST_ID });
      });
  });

  const repayErrors = [
    { code: BANKING_ERRORS.paymentPending, status: 409, amount: 6000, state: "has a loan with a payment pending" },
    { code: BANKING_ERRORS.invalidAmount, status: 400, amount: 999999999, state: "has an active loan" }
  ];
  for (const e of repayErrors) {
    it(`POST repayments: ${e.code}`, async () => {
      await interaction(e.state, `POST /api/banking/loans/{loanId}/repayments: ${e.code}`, "POST", `/api/banking/loans/${LOAN_ID}/repayments`, { amount: e.amount })
        .willRespondWith(e.status, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(e.code)))
        .executeTest(async (server) => {
          useMockServer(server);
          await expectError(() => repayLoan(LOAN_ID, e.amount), e.status, e.code);
        });
    });
  }

  it("POST repay-all", async () => {
    await interaction("has an active loan", "POST /api/banking/loans/{loanId}/repay-all", "POST", `/api/banking/loans/${LOAN_ID}/repay-all`)
      .willRespondWith(202, (b) => b.headers(JSON_HEADERS).jsonBody(repaymentAccepted))
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await repayAll(LOAN_ID)).requestId).toBe(REQUEST_ID);
      });
  });

  it("POST shorten", async () => {
    await interaction("has an active loan", "POST /api/banking/loans/{loanId}/shorten", "POST", `/api/banking/loans/${LOAN_ID}/shorten`, { weeks: 2 })
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody({ ...loanDetail, termWeeks: integer(6), weeksLeft: integer(6) }))
      .executeTest(async (server) => {
        useMockServer(server);
        const loan = await shortenLoan(LOAN_ID, 2);
        expect(loan.weeksLeft).toBe(6);
      });
  });

  const shortenErrors = [
    { code: BANKING_ERRORS.paymentPending, status: 409, weeks: 2, state: "has a loan with a payment pending" },
    { code: BANKING_ERRORS.invalidTerm, status: 400, weeks: 8, state: "has an active loan" }
  ];
  for (const e of shortenErrors) {
    it(`POST shorten: ${e.code}`, async () => {
      await interaction(e.state, `POST /api/banking/loans/{loanId}/shorten: ${e.code}`, "POST", `/api/banking/loans/${LOAN_ID}/shorten`, { weeks: e.weeks })
        .willRespondWith(e.status, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(e.code)))
        .executeTest(async (server) => {
          useMockServer(server);
          await expectError(() => shortenLoan(LOAN_ID, e.weeks), e.status, e.code);
        });
    });
  }
});

describe("web -> banking-service: extending a loan (round 10)", () => {
  it("POST extend", async () => {
    await interaction("has an active loan", "POST /api/banking/loans/{loanId}/extend", "POST", `/api/banking/loans/${LOAN_ID}/extend`, { weeks: 4 })
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody({ ...loanDetail, termWeeks: integer(12), weeksLeft: integer(11) }))
      .executeTest(async (server) => {
        useMockServer(server);
        const loan = await extendLoan(LOAN_ID, 4);
        expect(loan.weeksLeft).toBe(11);
      });
  });

  const missing = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e94";
  const extendErrors = [
    { code: BANKING_ERRORS.loanNotActive, status: 409, weeks: 4, loanId: LOAN_ID, state: "has a loan that is no longer active" },
    { code: BANKING_ERRORS.paymentPending, status: 409, weeks: 4, loanId: LOAN_ID, state: "has a loan with a payment pending" },
    { code: BANKING_ERRORS.invalidTerm, status: 400, weeks: 99, loanId: LOAN_ID, state: "has an active loan" },
    { code: BANKING_ERRORS.loanNotFound, status: 404, weeks: 4, loanId: missing, state: "has an active loan" }
  ];
  for (const e of extendErrors) {
    it(`POST extend: ${e.code}`, async () => {
      await interaction(e.state, `POST /api/banking/loans/{loanId}/extend: ${e.code}`, "POST", `/api/banking/loans/${e.loanId}/extend`, { weeks: e.weeks })
        .willRespondWith(e.status, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(e.code)))
        .executeTest(async (server) => {
          useMockServer(server);
          await expectError(() => extendLoan(e.loanId, e.weeks), e.status, e.code);
        });
    });
  }
});

describe("web -> banking-service: market loans and the rating (round 12)", () => {
  const BB = "has a BB rating and no market loan";
  const WAITING = "has a market loan waiting for its forecast day";
  const JUDGED = "has a judged market loan";
  const DAY = (example: string) => regex("\\d{4}-\\d{2}-\\d{2}", example);
  const MARKET_LOAN_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e77";

  const RATING = regex("C|B|BB|BBB|A|AA|AAA", "BB");
  // The rating is matched by shape: "has a judged market loan without a result" serves B (READY-finance-api.md).
  const rating = (pending: unknown, judgements: unknown) => ({
    rating: RATING,
    score: integer(25),
    ratingFloor: integer(20),
    nextRatingAt: integer(30),
    marketCapacity: integer(500000),
    marketOutstanding: integer(0),
    pending,
    judgements
  });
  const judgement = (actual: unknown, scoreChange: number) => ({
    loanId: string(MARKET_LOAN_ID),
    forecastGameDay: DAY("2026-12-23"),
    forecast: integer(12000),
    actual,
    scoreChange: integer(scoreChange),
    ratingAfter: RATING
  });

  it("GET rating: pending null, no judgement", () =>
    interaction(BB, "GET /api/banking/rating", "GET", "/api/banking/rating")
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(rating(null, [])))
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await getRating()).toEqual({ rating: "BB", score: 25, ratingFloor: 20, nextRatingAt: 30, marketCapacity: 500000, marketOutstanding: 0, pending: null, judgements: [] });
      }));

  it("GET rating: pending forecast", () =>
    interaction(WAITING, "GET /api/banking/rating: pending", "GET", "/api/banking/rating")
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody({ ...rating({ loanId: string(MARKET_LOAN_ID), forecastGameDay: DAY("2026-12-23"), forecast: integer(12000) }, []), marketOutstanding: integer(100000) })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const r = await getRating();
        expect(r.pending).toEqual({ loanId: MARKET_LOAN_ID, forecastGameDay: "2026-12-23", forecast: 12000 });
        expect(r.marketOutstanding).toBe(100000);
      }));

  it("GET rating: a judgement", () =>
    interaction(JUDGED, "GET /api/banking/rating: judgement", "GET", "/api/banking/rating")
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(rating(null, eachLike(judgement(integer(12500), 4), 1))))
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await getRating()).judgements[0]).toEqual({ loanId: MARKET_LOAN_ID, forecastGameDay: "2026-12-23", forecast: 12000, actual: 12500, scoreChange: 4, ratingAfter: "BB" });
      }));

  it("GET rating: a judgement without a result (actual null)", () =>
    interaction("has a judged market loan without a result", "GET /api/banking/rating: judgement without a result", "GET", "/api/banking/rating")
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(rating(null, eachLike(judgement(null, -10), 1))))
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await getRating()).judgements[0]).toMatchObject({ actual: null, scoreChange: -10 });
      }));

  const quoteQuery = { bankId: "MINIBANK", principal: "100000", termWeeks: "4" };
  it("GET market-quote", () =>
    interaction(BB, "GET /api/banking/market-quote", "GET", "/api/banking/market-quote", undefined, quoteQuery)
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody({
          bankId: string("MINIBANK"),
          principal: integer(100000),
          termWeeks: integer(4),
          annualRateBp: integer(1100),
          ratingAdjustmentBp: integer(100),
          charges: integer(846),
          total: integer(100846),
          weeklyPayment: integer(25212),
          rating: RATING,
          forecastGameDay: DAY("2026-12-23")
        })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await getMarketQuote({ bankId: "MINIBANK", principal: 100000, termWeeks: 4 })).toEqual({
          bankId: "MINIBANK",
          principal: 100000,
          termWeeks: 4,
          annualRateBp: 1100,
          ratingAdjustmentBp: 100,
          charges: 846,
          total: 100846,
          weeklyPayment: 25212,
          rating: "BB",
          forecastGameDay: "2026-12-23"
        });
      }));

  const request = { bankId: "MINIBANK", principal: 100000, termWeeks: 4, forecast: 12000 };
  const unjudged = { forecastGameDay: DAY("2026-12-23"), forecast: integer(12000), actual: null, scoreChange: null };
  it("POST market-loans", () =>
    interaction(BB, "POST /api/banking/market-loans", "POST", "/api/banking/market-loans", request)
      .willRespondWith(202, (b) =>
        b.headers(JSON_HEADERS).jsonBody({
          loanId: string(MARKET_LOAN_ID),
          status: "PENDING_DISBURSEMENT",
          principal: integer(100000),
          annualRateBp: integer(1100),
          charges: integer(846),
          total: integer(100846),
          weeklyPayment: integer(25212),
          kind: "MARKET",
          forecast: unjudged
        })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await takeMarketLoan(request)).toMatchObject({
          loanId: MARKET_LOAN_ID,
          status: "PENDING_DISBURSEMENT",
          kind: "MARKET",
          forecast: { forecastGameDay: "2026-12-23", forecast: 12000, actual: null, scoreChange: null }
        });
      }));

  const marketErrors = [
    // READY-finance-api.md: a missing, null or fractional forecast is banking.invalid_forecast.
    { state: BB, code: BANKING_ERRORS.invalidForecast, status: 400, body: { ...request, forecast: 12000.5 } },
    { state: BB, code: BANKING_ERRORS.invalidTerm, status: 400, body: { ...request, termWeeks: 5 } },
    { state: WAITING, code: BANKING_ERRORS.forecastPending, status: 409, body: request },
    { state: "has no results yet", code: BANKING_ERRORS.noResultsYet, status: 409, body: request },
    { state: "is refused a loan", code: BANKING_ERRORS.bankLocked, status: 409, body: { ...request, bankId: "HARBOUR" } },
    // The existing state, extended: any bank but MINIBANK is locked, MINIBANK answers defaulted.
    { state: "is refused a loan", code: BANKING_ERRORS.defaulted, status: 409, body: request }
  ];
  for (const e of marketErrors) {
    it(`POST market-loans: ${e.code}`, () =>
      interaction(e.state, `POST /api/banking/market-loans: ${e.code}`, "POST", "/api/banking/market-loans", e.body)
        .willRespondWith(e.status, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(e.code)))
        .executeTest(async (server) => {
          useMockServer(server);
          await expectError(() => takeMarketLoan(e.body), e.status, e.code);
        }));
  }

  it("POST market-loans: banking.market_capacity_exceeded (capacity, outstanding)", () =>
    interaction("has a C rating", `POST /api/banking/market-loans: ${BANKING_ERRORS.marketCapacityExceeded}`, "POST", "/api/banking/market-loans", request)
      .willRespondWith(409, (b) => b.headers(PROBLEM_HEADERS).jsonBody({ ...problem(BANKING_ERRORS.marketCapacityExceeded), capacity: integer(0), outstanding: integer(0) }))
      .executeTest(async (server) => {
        useMockServer(server);
        await expect(takeMarketLoan(request)).rejects.toMatchObject({ status: 409, code: BANKING_ERRORS.marketCapacityExceeded, properties: { capacity: 0, outstanding: 0 } });
      }));

  const marketLoan = (forecast: unknown) => ({ ...loanSummary, loanId: string(MARKET_LOAN_ID), termWeeks: integer(4), weeksLeft: integer(4), kind: "MARKET", forecast });
  it("GET loans: a market loan waiting for its forecast day", () =>
    interaction(WAITING, "GET /api/banking/loans: market loan, forecast not judged", "GET", "/api/banking/loans")
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(eachLike(marketLoan(unjudged), 1)))
      .executeTest(async (server) => {
        useMockServer(server);
        const [loan] = await listLoans();
        expect(loan).toMatchObject({ loanId: MARKET_LOAN_ID, kind: "MARKET", forecast: { forecastGameDay: "2026-12-23", forecast: 12000, actual: null, scoreChange: null } });
      }));

  it("GET loans: a judged market loan", () =>
    interaction(JUDGED, "GET /api/banking/loans: market loan, forecast judged", "GET", "/api/banking/loans")
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody(eachLike(marketLoan({ forecastGameDay: DAY("2026-12-23"), forecast: integer(12000), actual: integer(12500), scoreChange: integer(4) }), 1))
      )
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await listLoans())[0]?.forecast).toEqual({ forecastGameDay: "2026-12-23", forecast: 12000, actual: 12500, scoreChange: 4 });
      }));
});
