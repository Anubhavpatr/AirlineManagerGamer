import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import * as http from "../../../shared/api/httpClient";
import {
  BANKING_ERRORS,
  CreditRatingSchema,
  getMarketQuote,
  getRating,
  LoanSchema,
  MarketLoanAcceptedSchema,
  MarketQuoteSchema,
  takeMarketLoan
} from "../api/bankingApi";
import { bank, creditRating, loan, marketQuote } from "../testing/fixtures";
import { capacityFrom, errorMessage } from "./messages";
import {
  capacityLeft,
  judgementWord,
  loanForecastText,
  loanKindOf,
  marketLoanDraftError,
  nextRating,
  parseForecast,
  ratingWord,
  scoreBar,
  scoreTone,
  signedScore
} from "./rating";

afterEach(() => vi.restoreAllMocks());

const judgement = { loanId: "m-1", forecastGameDay: "2066-12-23", forecast: 12_000, actual: 12_500, scoreChange: 4, ratingAfter: "BB" as const };
const accepted = {
  loanId: "m-1",
  status: "PENDING_DISBURSEMENT",
  principal: 100_000,
  annualRateBp: 1100,
  charges: 846,
  total: 100_846,
  weeklyPayment: 25_212,
  kind: "MARKET",
  forecast: { forecastGameDay: "2066-12-23", forecast: 12_000, actual: null, scoreChange: null }
};

describe("round 12 banking schemas", () => {
  it("rating: pending null or set, judgements with and without an actual, nextRatingAt null at AAA", () => {
    expect(CreditRatingSchema.parse(creditRating()).pending).toBeNull();
    expect(CreditRatingSchema.parse(creditRating({ pending: { loanId: "m-1", forecastGameDay: "2066-12-23", forecast: -3_000 } })).pending?.forecast).toBe(-3_000);
    expect(CreditRatingSchema.parse(creditRating({ judgements: [judgement, { ...judgement, actual: null, scoreChange: -10, ratingAfter: "B" }] })).judgements[1]?.actual).toBeNull();
    expect(CreditRatingSchema.parse(creditRating({ rating: "AAA", score: 69, ratingFloor: 60, nextRatingAt: null })).nextRatingAt).toBeNull();
    expect(CreditRatingSchema.safeParse({ ...creditRating(), rating: "D" }).success).toBe(false);
    expect(CreditRatingSchema.safeParse({ ...creditRating(), judgements: [{ ...judgement, ratingAfter: "AAAA" }] }).success).toBe(false);
    const { nextRatingAt: _n, ...missing } = creditRating();
    expect(CreditRatingSchema.safeParse(missing).success).toBe(false);
  });

  it("a game day is read as text, an ISO date or a day number", () => {
    expect(CreditRatingSchema.parse(creditRating({ pending: { loanId: "m-1", forecastGameDay: 23 as unknown as string, forecast: 1 } })).pending?.forecastGameDay).toBe("23");
  });

  it("market quote and the market loan's 202", () => {
    expect(MarketQuoteSchema.parse(marketQuote({ ratingAdjustmentBp: -150, rating: "AAA" })).ratingAdjustmentBp).toBe(-150);
    expect(MarketQuoteSchema.safeParse({ ...marketQuote(), rating: "X" }).success).toBe(false);
    expect(MarketLoanAcceptedSchema.parse(accepted)).toMatchObject({ kind: "MARKET", forecast: { actual: null, scoreChange: null } });
    expect(MarketLoanAcceptedSchema.safeParse({ ...accepted, kind: "PAYDAY" }).success).toBe(false);
  });

  it("loans: kind and forecast additive; express loans with forecast null; older backends without either", () => {
    expect(LoanSchema.parse(loan({ kind: "EXPRESS", forecast: null })).forecast).toBeNull();
    expect(LoanSchema.parse(loan()).kind).toBeUndefined();
    expect(LoanSchema.parse({ ...loan(), kind: "MARKET", forecast: { forecastGameDay: "2066-12-23", forecast: 1, actual: 2, scoreChange: 4 } }).forecast?.scoreChange).toBe(4);
    expect(LoanSchema.safeParse({ ...loan(), forecast: { forecastGameDay: "2066-12-23", forecast: 1.5 } }).success).toBe(false);
  });

  it("api functions call the frozen paths", async () => {
    const get = vi.spyOn(http, "httpGet").mockResolvedValue(creditRating());
    const post = vi.spyOn(http, "httpPost").mockResolvedValue(accepted);
    await getRating();
    expect(get).toHaveBeenLastCalledWith("/banking/rating", CreditRatingSchema);
    await getMarketQuote({ bankId: "MINIBANK", principal: 100_000, termWeeks: 4 });
    expect(get).toHaveBeenLastCalledWith("/banking/market-quote?bankId=MINIBANK&principal=100000&termWeeks=4", MarketQuoteSchema);
    await takeMarketLoan({ bankId: "MINIBANK", principal: 100_000, termWeeks: 4, forecast: -500 });
    expect(post).toHaveBeenLastCalledWith("/banking/market-loans", { bankId: "MINIBANK", principal: 100_000, termWeeks: 4, forecast: -500 }, MarketLoanAcceptedSchema);
  });
});

describe("rating words and the score bar", () => {
  it("has a word for each rating and the next one", () => {
    expect(ratingWord("C")).toBe("Very weak");
    expect(ratingWord("BB")).toBe("Fair");
    expect(ratingWord("AAA")).toBe("Exceptional");
    expect(nextRating("BB")).toBe("BBB");
    expect(nextRating("AAA")).toBeNull();
  });

  it("places the score between ratingFloor and nextRatingAt", () => {
    expect(scoreBar(creditRating())).toEqual({ position: 0.5, text: "Score 25: 5 points to BBB (at 30)." });
    expect(scoreBar(creditRating({ rating: "C", score: 0, ratingFloor: 0, nextRatingAt: 10 }))).toEqual({ position: 0, text: "Score 0: 10 points to B (at 10)." });
    expect(scoreBar(creditRating({ score: 29 })).text).toBe("Score 29: 1 point to BBB (at 30).");
    expect(scoreBar(creditRating({ rating: "AAA", score: 65, ratingFloor: 60, nextRatingAt: null }))).toEqual({ position: 1, text: "Score 65: the top rating." });
  });

  it("capacity left never goes below 0", () => {
    expect(capacityLeft(creditRating())).toBe(500_000);
    expect(capacityLeft(creditRating({ marketOutstanding: 100_000 }))).toBe(400_000);
    expect(capacityLeft(creditRating({ marketCapacity: 0, marketOutstanding: 250_000 }))).toBe(0);
  });
});

describe("judgement words (M-a bands)", () => {
  it.each([
    [4, 12_500, "Forecast met closely"],
    [2, 12_500, "Forecast met"],
    [0, 99_000, "Met, but the forecast was far too low: no reward"],
    [-2, 11_900, "Small shortfall"],
    [-5, 10_000, "Shortfall"],
    [-10, 2_000, "Large shortfall"],
    [-10, null, "No result that day: counted as a large shortfall"]
  ])("%i (actual %s): %s", (scoreChange, actual, word) => {
    expect(judgementWord({ scoreChange, actual })).toBe(word);
  });

  it("signs the score change and colours it", () => {
    expect(signedScore(4)).toBe("+4");
    expect(signedScore(-10)).toBe("−10");
    expect(signedScore(0)).toBe("0");
    expect([scoreTone(2), scoreTone(-2), scoreTone(0)]).toEqual(["up", "down", "even"]);
  });
});

describe("market-loan form check", () => {
  const context = { defaulted: false, forecastPending: false, capacityLeft: 500_000 };
  const minibank = bank();

  it("parses a forecast: whole, negative allowed", () => {
    expect(parseForecast("12000")).toBe(12_000);
    expect(parseForecast("-3000")).toBe(-3_000);
    expect(parseForecast("−3000")).toBe(-3_000);
    expect(parseForecast("1.5")).toBeNull();
    expect(parseForecast("")).toBeNull();
    expect(parseForecast("12k")).toBeNull();
  });

  it("accepts a valid draft and ignores the bank's express maximum", () => {
    expect(marketLoanDraftError("100000", 4, minibank, "12000", context)).toBeNull();
    expect(marketLoanDraftError("400000", 4, bank({ availableToBorrow: 0 }), "-5", context)).toBeNull();
  });

  it("refuses with a reason", () => {
    expect(marketLoanDraftError("100000", 4, minibank, "12000", { ...context, defaulted: true })).toMatch(/in default/);
    expect(marketLoanDraftError("100000", 4, minibank, "12000", { ...context, forecastPending: true })).toMatch(/not been judged/);
    expect(marketLoanDraftError("100000", 4, minibank, "12000", { ...context, capacityLeft: 0 })).toMatch(/no room/);
    expect(marketLoanDraftError("600000", 4, minibank, "12000", context)).toBe("Your rating lets you borrow at most 500,000 cash more on the markets.");
    expect(marketLoanDraftError("9999", 4, minibank, "12000", context)).toBe("Borrow at least 10,000 cash.");
    expect(marketLoanDraftError("100000", 5, minibank, "12000", context)).toBe("Choose one of the bank's terms.");
    expect(marketLoanDraftError("100000", 4, minibank, "", context)).toMatch(/forecast/);
    expect(marketLoanDraftError("100000", 4, bank({ unlocked: false }), "1", context)).toBe("This bank is locked.");
    expect(marketLoanDraftError("100000", 4, null, "1", context)).toBe("Choose a bank.");
    expect(marketLoanDraftError("100000", 4, minibank, "12000", { ...context, capacityLeft: null })).toBeNull();
  });
});

describe("loan kind and forecast in the list", () => {
  it("an older backend's loan is express", () => {
    expect(loanKindOf(undefined)).toBe("EXPRESS");
    expect(loanKindOf("MARKET")).toBe("MARKET");
  });

  it("words the forecast, unjudged and judged", () => {
    expect(loanForecastText({ forecastGameDay: "2066-12-23", forecast: 12_000, actual: null, scoreChange: null })).toBe("Forecast for 2066-12-23: 12,000 cash, judged on that day.");
    expect(loanForecastText({ forecastGameDay: "2066-12-23", forecast: 12_000, actual: 12_500, scoreChange: 4 })).toBe(
      "Forecast for 2066-12-23: 12,000 cash; actual 12,500 cash. Forecast met closely (+4)."
    );
    expect(loanForecastText({ forecastGameDay: "2066-12-23", forecast: 12_000, actual: null, scoreChange: -10 })).toBe(
      "Forecast for 2066-12-23: 12,000 cash; no result. No result that day: counted as a large shortfall (−10)."
    );
  });
});

describe("market-loan messages", () => {
  it("has words for every new code", () => {
    for (const code of [BANKING_ERRORS.bankNotFound, BANKING_ERRORS.invalidForecast, BANKING_ERRORS.forecastPending, BANKING_ERRORS.marketCapacityExceeded, BANKING_ERRORS.noResultsYet]) {
      expect(errorMessage(new ApiError(409, code, "raw"))).not.toBe("raw");
    }
  });

  it("market_capacity_exceeded words the capacity and outstanding when the server sends them", () => {
    const error = new ApiError(409, BANKING_ERRORS.marketCapacityExceeded, "raw", { capacity: 500_000, outstanding: 450_000 });
    expect(capacityFrom(error)).toEqual({ capacity: 500_000, outstanding: 450_000 });
    expect(errorMessage(error)).toBe("This is more than your rating lets you borrow on the markets: capacity 500,000 cash, 450,000 already borrowed, 50,000 left.");
    expect(capacityFrom(new ApiError(409, BANKING_ERRORS.marketCapacityExceeded, "raw"))).toBeNull();
    expect(errorMessage(new ApiError(409, BANKING_ERRORS.marketCapacityExceeded, "raw"))).toBe("This is more than your rating lets you borrow on the markets.");
  });
});
