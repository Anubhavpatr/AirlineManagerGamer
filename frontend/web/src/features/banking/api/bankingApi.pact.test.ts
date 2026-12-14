// @vitest-environment node
import { MatchersV3 } from "@pact-foundation/pact";
import { describe, expect, it } from "vitest";
import { httpPost } from "../../../shared/api/httpClient";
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
  getLoan,
  getLoanQuote,
  listBanks,
  LoanSchema,
  listLoans,
  repayAll,
  repayLoan,
  shortenLoan,
  takeLoan
} from "./bankingApi";

/**
 * Consumer pact `web` -> `banking-service` (ADR 0034): the Bank page. Banks (`unlockResearchId`
 * null for the starter bank), a quote, taking a loan, the loan list and detail, repayments and
 * shortening, with each error code the page maps to words where the endpoint can answer it.
 * Round 10 (Part 2): extending a loan's term, `POST /api/banking/loans/{loanId}/extend`, with its four
 * error codes. The page's api function comes with feature/staff-ui; until then `extendLoan` below
 * posts the brief's body and reads the answer with the loan schema.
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

/** Local stand-in for the round 10 api function (READY-staff-api.md): `{ weeks }` in, the loan detail out. */
function extendLoan(loanId: string, weeks: number) {
  return httpPost(`/banking/loans/${loanId}/extend`, { weeks }, LoanSchema);
}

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
    { code: "banking.loan_not_active", status: 409, weeks: 4, loanId: LOAN_ID, state: "has a loan that is no longer active" },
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
