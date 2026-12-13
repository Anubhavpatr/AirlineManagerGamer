import { describe, expect, it } from "vitest";
import { z } from "zod";
import { bank, loan } from "../testing/fixtures";
import { BankListSchema, LoanAcceptedSchema, LoanListSchema, LoanQuoteSchema, LoanSchema, RepaymentAcceptedSchema } from "./bankingApi";

const accepted = { loanId: "l-1", status: "PENDING_DISBURSEMENT", principal: 1_000_000, annualRateBp: 1200, charges: 9_230, total: 1_009_230, weeklyPayment: 252_308 };
const withInstallments = loan({ installments: [{ installment: 1, amount: 252_308, status: "PAID" }, { installment: 2, amount: 252_308, status: "MISSED", penalty: 12_615 }] });

/** One valid and one invalid sample per response schema of the banking api module. */
const cases: Array<[name: string, schema: z.ZodType, valid: unknown, invalid: unknown]> = [
  ["Bank list", BankListSchema, [bank(), bank({ bankId: "HARBOUR", unlocked: false, unlockResearchId: "GEN-BANK-1" })], [{ ...bank(), rate: { currentBp: 1200, minBp: 800, maxBp: 1600 } }]],
  ["Loan quote", LoanQuoteSchema, { annualRateBp: 1200, charges: 9_230, total: 1_009_230, weeklyPayment: 252_308 }, { annualRateBp: 12.5, charges: 9_230, total: 1_009_230, weeklyPayment: 252_308 }],
  ["Loan accepted (202)", LoanAcceptedSchema, accepted, { ...accepted, status: "REQUESTED" }],
  ["Loan list", LoanListSchema, [loan(), loan({ loanId: "l-2", status: "CLOSED", remaining: 0, weeksLeft: 0 })], [{ ...loan(), status: "PAID_OFF" }]],
  ["Loan detail / shorten (200)", LoanSchema, withInstallments, { ...withInstallments, installments: [{ installment: 1, amount: -1, status: "PAID" }] }],
  ["Repayment accepted (202)", RepaymentAcceptedSchema, { loanId: "l-1", requestId: "q-1" }, { requestId: "q-1" }]
];

describe("banking response schemas", () => {
  it.each(cases)("%s accepts a valid sample", (_name, schema, valid) => {
    expect(schema.safeParse(valid).success).toBe(true);
  });

  it.each(cases)("%s rejects an invalid sample", (_name, schema, _valid, invalid) => {
    expect(schema.safeParse(invalid).success).toBe(false);
  });

  it("accepts a loan without the fields the brief does not freeze, and with them null", () => {
    const { remaining: _r, weeksLeft: _w, consecutiveMisses: _c, paymentPending: _p, ...bare } = loan();
    expect(LoanSchema.safeParse(bare).success).toBe(true);
    expect(LoanSchema.safeParse({ ...bare, remaining: null, weeksLeft: null, installments: null, nextDueAt: null }).success).toBe(true);
    const { unlockResearchId: _u, ...starter } = bank();
    expect(BankListSchema.safeParse([starter]).success).toBe(true);
  });

  it("keeps the instants under the names banking-service's LoanResponse sends", () => {
    const parsed = LoanSchema.parse({
      ...loan(),
      nextDueAt: "2026-12-20T00:00:00Z",
      requestedAt: "2026-12-13T00:00:00Z",
      disbursedAt: "2026-12-13T00:00:01Z",
      repayments: [],
      installments: [{ installment: 1, amount: 252_308, penalty: 0, status: "PAID", dueAt: "2026-12-20T00:00:00Z", requestedAt: "2026-12-20T00:00:05Z", resolvedAt: "2026-12-20T00:00:06Z" }]
    });
    expect(parsed.nextDueAt).toBe("2026-12-20T00:00:00Z");
    expect(parsed.requestedAt).toBe("2026-12-13T00:00:00Z");
    expect(parsed.installments?.[0]?.resolvedAt).toBe("2026-12-20T00:00:06Z");
  });
});
