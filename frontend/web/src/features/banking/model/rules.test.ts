import { describe, expect, it } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { BANKING_ERRORS } from "../api/bankingApi";
import { bank, loan } from "../testing/fixtures";
import {
  hasDefaulted,
  installmentStatusText,
  isLoanSettled,
  loanDraftError,
  maxShortenWeeks,
  repaymentDraftError,
  shortenedWeeklyPayment,
  weeklyPaymentAfterRepayment
} from "./loans";
import { errorMessage } from "./messages";
import { formatRate, gaugePosition, rateLevel, sparklinePoints, trendText } from "./rates";

describe("rates", () => {
  it("formats basis points as percent", () => {
    expect(formatRate(825)).toBe("8.25 %");
    expect(formatRate(800)).toBe("8 %");
    expect(formatRate(450)).toBe("4.5 %");
    expect(formatRate(0)).toBe("0 %");
  });

  it("places the current rate between min and max, clamped", () => {
    expect(gaugePosition(800, 800, 1600)).toBe(0);
    expect(gaugePosition(1600, 800, 1600)).toBe(1);
    expect(gaugePosition(1200, 800, 1600)).toBe(0.5);
    expect(gaugePosition(700, 800, 1600)).toBe(0);
    expect(gaugePosition(1700, 800, 1600)).toBe(1);
    expect(gaugePosition(900, 900, 900)).toBe(0.5);
    expect(rateLevel(0.33)).toBe("Low");
    expect(rateLevel(0.34)).toBe("Average");
    expect(rateLevel(2 / 3)).toBe("Average");
    expect(rateLevel(0.67)).toBe("High");
  });

  it("draws the sparkline on the bank's band, x evenly spaced, max at the top", () => {
    expect(sparklinePoints([800, 1200, 1600], 800, 1600, 100, 20)).toBe("0,20 50,10 100,0");
    expect(sparklinePoints([1000], 800, 1600, 100, 20)).toBe("50,15");
    expect(sparklinePoints([], 800, 1600, 100, 20)).toBe("");
    expect(trendText([1000, 1200])).toBe("rising");
    expect(trendText([1200, 1000])).toBe("falling");
    expect(trendText([1000, 1100, 1000])).toBe("steady");
  });
});

describe("loan form", () => {
  const b = bank();
  it("checks the principal against the minimum and what the bank still lends (boundaries included), and the term", () => {
    expect(loanDraftError("", 4, b, false)).toBe("Enter the amount to borrow.");
    expect(loanDraftError("10000.5", 4, b, false)).toBe("Enter a whole amount of cash.");
    expect(loanDraftError("9999", 4, b, false)).toBe("Borrow at least 10,000 cash.");
    expect(loanDraftError("10000", 4, b, false)).toBeNull();
    expect(loanDraftError("1500000", 4, b, false)).toBeNull();
    expect(loanDraftError("1500001", 4, b, false)).toBe("This bank lends you at most 1,500,000 cash now.");
    expect(loanDraftError("10000", 26, b, false)).toBe("Choose one of the bank's terms.");
    expect(loanDraftError("10000", null, b, false)).toBe("Choose one of the bank's terms.");
    expect(loanDraftError("10000", 4, b, true)).toMatch(/in default/);
    expect(loanDraftError("10000", 4, bank({ unlocked: false }), false)).toBe("This bank is locked.");
  });
});

describe("shorten preview: ceil(remaining / weeksLeft) after shortening", () => {
  it("matches the backend rule, rounding up", () => {
    expect(shortenedWeeklyPayment(1_000_000, 4, 1)).toBe(333_334); // 1,000,000 / 3
    expect(shortenedWeeklyPayment(1_000_000, 4, 2)).toBe(500_000);
    expect(shortenedWeeklyPayment(1_000_000, 4, 3)).toBe(1_000_000); // one week left: all of it
    expect(shortenedWeeklyPayment(1_000_001, 2, 1)).toBe(1_000_001);
  });

  it("refuses to leave no week, and unknown figures", () => {
    expect(shortenedWeeklyPayment(1_000_000, 4, 4)).toBeNull();
    expect(shortenedWeeklyPayment(1_000_000, 4, 0)).toBeNull();
    expect(shortenedWeeklyPayment(1_000_000, 4, 1.5)).toBeNull();
    expect(shortenedWeeklyPayment(null, 4, 1)).toBeNull();
    expect(shortenedWeeklyPayment(1_000_000, null, 1)).toBeNull();
    expect(maxShortenWeeks(4)).toBe(3);
    expect(maxShortenWeeks(1)).toBe(0);
    expect(maxShortenWeeks(null)).toBe(0);
  });

  it("previews a partial repayment the same way", () => {
    expect(weeklyPaymentAfterRepayment(1_000_000, 3, 100_000)).toBe(300_000);
    expect(weeklyPaymentAfterRepayment(1_000_000, 3, 1)).toBe(333_333);
    expect(weeklyPaymentAfterRepayment(1_000_000, 3, 1_000_001)).toBeNull();
    expect(repaymentDraftError("", 1_000_000, null)).toBe("Enter the amount to repay.");
    expect(repaymentDraftError("1000001", 1_000_000, null)).toBe("You owe 1,000,000 cash on this loan.");
    expect(repaymentDraftError("1000000", 1_000_000, 1_000_000)).toBeNull();
    expect(repaymentDraftError("500001", 1_000_000, 500_000)).toBe("You have 500,000 cash.");
  });
});

describe("loan poll stop condition", () => {
  it("a new loan settles once it is no longer PENDING_DISBURSEMENT", () => {
    expect(isLoanSettled(loan({ status: "PENDING_DISBURSEMENT" }), undefined)).toBe(false);
    expect(isLoanSettled(loan({ status: "ACTIVE" }), undefined)).toBe(true);
  });

  it("a repayment settles on paymentPending false, else on a changed remaining or CLOSED", () => {
    const wait = { remaining: 1_009_230 };
    expect(isLoanSettled(loan({ paymentPending: true }), wait)).toBe(false);
    expect(isLoanSettled(loan({ paymentPending: false }), wait)).toBe(true);
    expect(isLoanSettled(loan({ paymentPending: undefined }), wait)).toBe(false);
    expect(isLoanSettled(loan({ paymentPending: undefined, remaining: 900_000 }), wait)).toBe(true);
    expect(isLoanSettled(loan({ paymentPending: null, status: "CLOSED" }), wait)).toBe(true);
  });

  it("finds a defaulted loan and words installment statuses", () => {
    expect(hasDefaulted([loan(), loan({ status: "DEFAULTED" })])).toBe(true);
    expect(hasDefaulted([loan()])).toBe(false);
    expect(installmentStatusText("PAID")).toBe("Paid");
    expect(installmentStatusText("MISSED")).toBe("Missed");
    expect(installmentStatusText("WAIVED")).toBe("Waived");
  });
});

describe("banking messages", () => {
  it("has words for every banking.* code and falls back to the detail", () => {
    for (const code of Object.values(BANKING_ERRORS)) expect(errorMessage(new ApiError(409, code, "raw"))).not.toBe("raw");
    expect(errorMessage(new ApiError(409, BANKING_ERRORS.defaulted, "raw"))).toBe("A loan is in default. Repay it before taking a new one.");
    expect(errorMessage(new ApiError(500, "x.y", "raw"))).toBe("raw");
  });
});
