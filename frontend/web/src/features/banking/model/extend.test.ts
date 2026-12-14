import { describe, expect, it } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { BANKING_ERRORS } from "../api/bankingApi";
import { bank, loan } from "../testing/fixtures";
import { extendBlockedReason, extendedWeeklyPayment, extensionCharges, longestTermWeeks, maxExtendWeeks } from "./loans";
import { errorMessage, extendErrorMessage } from "./messages";

/** Round 10 (brief B2): the loan term extension rules. */
describe("extension bounds: 1..longest term − weeks left", () => {
  it("takes the bank's longest term", () => {
    expect(longestTermWeeks(bank())).toBe(12);
    expect(longestTermWeeks(bank({ termsWeeks: [26, 4, 8] }))).toBe(26);
    expect(longestTermWeeks(bank({ termsWeeks: [] }))).toBeNull();
    expect(longestTermWeeks(undefined)).toBeNull();
  });

  it("allows up to the longest term, nothing at it, nothing when unknown", () => {
    expect(maxExtendWeeks(4, 12)).toBe(8);
    expect(maxExtendWeeks(11, 12)).toBe(1);
    expect(maxExtendWeeks(12, 12)).toBe(0);
    expect(maxExtendWeeks(13, 12)).toBe(0);
    expect(maxExtendWeeks(null, 12)).toBe(0);
    expect(maxExtendWeeks(4, null)).toBe(0);
  });
});

describe("extension preview: the backend's rule", () => {
  it("extra charges = ceil(remaining × rateBp × weeks / 520,000), rounding up", () => {
    expect(extensionCharges(1_009_230, 1200, 1)).toBe(2_329); // 2,328.99…
    expect(extensionCharges(520_000, 1000, 1)).toBe(1_000); // exact
    expect(extensionCharges(520_000, 1000, 2)).toBe(2_000);
    expect(extensionCharges(1, 1, 1)).toBe(1);
    expect(extensionCharges(0, 1200, 3)).toBe(0);
    expect(extensionCharges(null, 1200, 1)).toBeNull();
    expect(extensionCharges(1_000, 1200, 0)).toBeNull();
    expect(extensionCharges(1_000, 1200, 1.5)).toBeNull();
  });

  it("new weekly payment = ceil((remaining + extra) / (weeksLeft + weeks))", () => {
    expect(extendedWeeklyPayment(1_009_230, 4, 1200, 1)).toBe(202_312);
    expect(extendedWeeklyPayment(520_000, 1, 1000, 1)).toBe(260_500);
    expect(extendedWeeklyPayment(1_009_230, null, 1200, 1)).toBeNull();
  });
});

describe("when a loan can be extended", () => {
  it("only ACTIVE, with no payment pending", () => {
    expect(extendBlockedReason(loan(), false)).toBeNull();
    expect(extendBlockedReason(loan({ paymentPending: true }), false)).toMatch(/still being processed/);
    expect(extendBlockedReason(loan(), true)).toMatch(/still being processed/);
    for (const status of ["PENDING_DISBURSEMENT", "CLOSED", "DEFAULTED"] as const) expect(extendBlockedReason(loan({ status }), false)).toBe("Only an active loan can be extended.");
  });

  it("words the four extension errors", () => {
    const words = (code: string) => extendErrorMessage(new ApiError(409, code, "raw"));
    expect(words(BANKING_ERRORS.loanNotActive)).toBe("Only an active loan can be extended. This one is being paid out, repaid or in default.");
    expect(words(BANKING_ERRORS.paymentPending)).toBe("A payment on this loan is still being processed. Extend it once the payment has settled.");
    expect(words(BANKING_ERRORS.invalidTerm)).toBe("The loan cannot be extended by that much: extend by at least 1 week and no longer than the bank's longest term.");
    expect(words(BANKING_ERRORS.loanNotFound)).toBe("This loan could not be found.");
    expect(errorMessage(new ApiError(400, BANKING_ERRORS.invalidTerm, "raw"))).toBe("This bank does not offer that term. Pick one of its terms."); // the loan form keeps its words
  });
});
