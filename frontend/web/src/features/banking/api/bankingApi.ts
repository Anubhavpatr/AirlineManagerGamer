import { z } from "zod";
import { httpGet, httpPost } from "../../../shared/api/httpClient";

/**
 * Mirrors banking-service's HTTP API (docs/next/round-8-research-loans-brief.md, section B "HTTP
 * API"; frozen for round 8). Versioned with the backend: change both together. The player is taken
 * from the JWT only. Every response is parsed with the schema next to it; the types are inferred.
 * Rates are basis points (1 % = 100 bp). The brief freezes the bank and quote shapes field by
 * field, but not the loan's: only what it names (status, amounts, term) is required, the rest is
 * `.nullable().optional()` (decision 7), so the app runs against a backend that leaves it out.
 */

const whole = z.number().int();
const amount = whole.min(0);
const bp = whole.min(0);

export const BankRateSchema = z.object({
  currentBp: bp,
  minBp: bp,
  maxBp: bp,
  /** The last 7 game days, oldest first. */
  last7DaysBp: z.array(bp)
});
export type BankRate = z.infer<typeof BankRateSchema>;

export const BankSchema = z.object({
  bankId: z.string(),
  name: z.string(),
  unlocked: z.boolean(),
  /** The general research that opens the bank; null for the starter bank. */
  unlockResearchId: z.string().nullable().optional(),
  maxOutstanding: amount,
  availableToBorrow: amount,
  termsWeeks: z.array(whole.positive()),
  rate: BankRateSchema
});
export type Bank = z.infer<typeof BankSchema>;

export const BankListSchema = z.array(BankSchema);

/** `GET /quote`: what a loan would cost, no side effects. */
export const LoanQuoteSchema = z.object({
  annualRateBp: bp,
  charges: amount,
  total: amount,
  weeklyPayment: amount
});
export type LoanQuote = z.infer<typeof LoanQuoteSchema>;

/** PENDING_DISBURSEMENT → ACTIVE → CLOSED or DEFAULTED. */
export const LoanStatusSchema = z.enum(["PENDING_DISBURSEMENT", "ACTIVE", "CLOSED", "DEFAULTED"]);
export type LoanStatus = z.infer<typeof LoanStatusSchema>;

/** The 202 of a new loan: the principal is requested from the wallet as a credit. */
export const LoanAcceptedSchema = z.object({
  loanId: z.string(),
  status: LoanStatusSchema,
  principal: amount,
  annualRateBp: bp,
  charges: amount,
  total: amount,
  weeklyPayment: amount
});
export type LoanAccepted = z.infer<typeof LoanAcceptedSchema>;

/** One weekly installment. The status is a string: the brief names PAID and MISSED only (decision 7). */
export const InstallmentSchema = z.object({
  installment: whole.min(0),
  amount: amount,
  status: z.string(),
  penalty: amount.nullable().optional(),
  /** ISO instants (display only), named as banking-service's `LoanResponse.InstallmentDto`. */
  dueAt: z.string().nullable().optional(),
  requestedAt: z.string().nullable().optional(),
  /** When the wallet answered (paid or missed); null while the debit is pending. */
  resolvedAt: z.string().nullable().optional()
});
export type Installment = z.infer<typeof InstallmentSchema>;

const opt = <T extends z.ZodType>(schema: T) => schema.nullable().optional();

export const LoanSchema = z.object({
  loanId: z.string(),
  bankId: z.string(),
  status: LoanStatusSchema,
  principal: amount,
  annualRateBp: bp,
  charges: amount,
  total: amount,
  weeklyPayment: amount,
  termWeeks: whole.positive(),
  /** What is still owed (penalties included). */
  remaining: opt(amount),
  /** Installments left to pay. */
  weeksLeft: opt(whole.min(0)),
  consecutiveMisses: opt(whole.min(0)),
  /** A repayment debit waits for the wallet (decision 9). */
  paymentPending: opt(z.boolean()),
  /** ISO instant of the next installment attempt; null unless ACTIVE (Java `LoanResponse.nextDueAt`). */
  nextDueAt: opt(z.string()),
  /** ISO instant the loan was asked for (Java `LoanResponse.requestedAt`). */
  requestedAt: opt(z.string()),
  /** On `GET /loans/{id}`; the list may leave it out. */
  installments: opt(z.array(InstallmentSchema))
});
export type Loan = z.infer<typeof LoanSchema>;

export const LoanListSchema = z.array(LoanSchema);

/** The 202 of a repayment (partial or all). */
export const RepaymentAcceptedSchema = z.object({ loanId: z.string(), requestId: z.string().nullable().optional() });
export type RepaymentAccepted = z.infer<typeof RepaymentAcceptedSchema>;

/** Stable error codes of banking-service the client has words for. */
export const BANKING_ERRORS = {
  bankLocked: "banking.bank_locked",
  amountOverLimit: "banking.amount_over_limit",
  invalidTerm: "banking.invalid_term",
  invalidAmount: "banking.invalid_amount",
  defaulted: "banking.defaulted",
  paymentPending: "banking.payment_pending",
  /** Round 10 (brief B2): extending a loan that is not ACTIVE. */
  loanNotActive: "banking.loan_not_active",
  loanNotFound: "banking.loan_not_found"
} as const;
export type BankingErrorCode = (typeof BANKING_ERRORS)[keyof typeof BANKING_ERRORS];

export interface LoanRequest {
  bankId: string;
  principal: number;
  termWeeks: number;
}

const loanPath = (id: string) => `/banking/loans/${encodeURIComponent(id)}`;

export function listBanks(): Promise<Bank[]> {
  return httpGet("/banking/banks", BankListSchema);
}

export function getLoanQuote({ bankId, principal, termWeeks }: LoanRequest): Promise<LoanQuote> {
  const query = new URLSearchParams({ bankId, principal: String(principal), termWeeks: String(termWeeks) });
  return httpGet(`/banking/quote?${query.toString()}`, LoanQuoteSchema);
}

export function takeLoan(request: LoanRequest): Promise<LoanAccepted> {
  return httpPost("/banking/loans", request, LoanAcceptedSchema);
}

/** Newest first. */
export function listLoans(): Promise<Loan[]> {
  return httpGet("/banking/loans", LoanListSchema);
}

export function getLoan(loanId: string): Promise<Loan> {
  return httpGet(loanPath(loanId), LoanSchema);
}

export function repayLoan(loanId: string, amountToRepay: number): Promise<RepaymentAccepted> {
  return httpPost(`${loanPath(loanId)}/repayments`, { amount: amountToRepay }, RepaymentAcceptedSchema);
}

export function repayAll(loanId: string): Promise<RepaymentAccepted> {
  return httpPost(`${loanPath(loanId)}/repay-all`, undefined, RepaymentAcceptedSchema);
}

/** `200`: the loan with the shorter term and the new weekly payment. */
export function shortenLoan(loanId: string, weeks: number): Promise<Loan> {
  return httpPost(`${loanPath(loanId)}/shorten`, { weeks }, LoanSchema);
}

/**
 * Round 10 (brief B2): `200` with the loan detail body, the term longer by `weeks`, the extra
 * charges added to `charges`, `total` and `remaining`, and the new weekly payment. Errors:
 * `banking.loan_not_active` 409, `banking.payment_pending` 409, `banking.invalid_term` 400,
 * `banking.loan_not_found` 404.
 */
export function extendLoan(loanId: string, weeks: number): Promise<Loan> {
  return httpPost(`${loanPath(loanId)}/extend`, { weeks }, LoanSchema);
}
