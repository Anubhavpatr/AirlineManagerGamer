import { z } from "zod";
import { httpGet, httpPost } from "../../../shared/api/httpClient";

/**
 * Mirrors banking-service's HTTP API (docs/next/round-8-research-loans-brief.md, section B "HTTP
 * API"; frozen for round 8). Versioned with the backend: change both together. The player is taken
 * from the JWT only. Every response is parsed with the schema next to it; the types are inferred.
 * Rates are basis points (1 % = 100 bp). The brief freezes the bank and quote shapes field by
 * field, but not the loan's: only what it names (status, amounts, term) is required, the rest is
 * `.nullable().optional()` (decision 7), so the app runs against a backend that leaves it out.
 * Round 12 (docs/next/round-12-brief.md, M-d): the rating, the market quote and market loans; the
 * loan's `kind` and `forecast` are additive.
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

/** Round 12 (brief M-b): an express loan (round 8) or a financial-markets loan with a forecast. */
export const LoanKindSchema = z.enum(["EXPRESS", "MARKET"]);
export type LoanKind = z.infer<typeof LoanKindSchema>;

/**
 * A game day as banking sends it. The brief does not freeze the type: an ISO date (as operations'
 * `gameDay`) or a day number are both read, as text (decision 6 of agent-trainingui.md).
 */
const gameDaySchema = z.union([z.string(), whole]).transform(String);

/** Round 12 (M-d): a market loan's forecast; `actual` and `scoreChange` null until judged. */
export const LoanForecastSchema = z.object({
  forecastGameDay: gameDaySchema,
  forecast: whole,
  actual: whole.nullable().optional(),
  scoreChange: whole.nullable().optional()
});
export type LoanForecast = z.infer<typeof LoanForecastSchema>;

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
  installments: opt(z.array(InstallmentSchema)),
  /** Additive (round 12, M-d): missing against an older backend means EXPRESS. */
  kind: opt(LoanKindSchema),
  /** Additive (round 12, M-d): null for express loans. */
  forecast: opt(LoanForecastSchema)
});
export type Loan = z.infer<typeof LoanSchema>;

export const LoanListSchema = z.array(LoanSchema);

/** Round 12 (M-a): the seven ratings, worst to best. */
export const RATINGS = ["C", "B", "BB", "BBB", "A", "AA", "AAA"] as const;
export const RatingSchema = z.enum(RATINGS);
export type Rating = z.infer<typeof RatingSchema>;

export const JudgementSchema = z.object({
  loanId: z.string(),
  forecastGameDay: gameDaySchema,
  forecast: whole,
  /** Null when the day had no result (judged as the worst shortfall). */
  actual: whole.nullable(),
  scoreChange: whole,
  ratingAfter: RatingSchema
});
export type Judgement = z.infer<typeof JudgementSchema>;

/** `GET /api/banking/rating` (round 12, M-d). */
export const CreditRatingSchema = z.object({
  rating: RatingSchema,
  score: whole.min(0),
  /** The score where the current rating starts. */
  ratingFloor: whole.min(0),
  /** The score of the next rating; null at AAA. */
  nextRatingAt: whole.min(0).nullable(),
  marketCapacity: amount,
  marketOutstanding: amount,
  /** The market loan whose forecast is not judged yet, or null. */
  pending: z.object({ loanId: z.string(), forecastGameDay: gameDaySchema, forecast: whole }).nullable(),
  /** Newest first, at most 10. */
  judgements: z.array(JudgementSchema)
});
export type CreditRating = z.infer<typeof CreditRatingSchema>;

/** `GET /api/banking/market-quote` (round 12, M-d): the bank's rate for the term plus the rating's adjustment. */
export const MarketQuoteSchema = z.object({
  bankId: z.string(),
  principal: amount,
  termWeeks: whole.positive(),
  annualRateBp: bp,
  /** Signed: negative lowers the rate. */
  ratingAdjustmentBp: whole,
  charges: amount,
  total: amount,
  weeklyPayment: amount,
  rating: RatingSchema,
  /** The game day the forecast is for (`today + 8`). */
  forecastGameDay: gameDaySchema
});
export type MarketQuote = z.infer<typeof MarketQuoteSchema>;

/** The 202 of a market loan: the loan body of `POST /loans` plus `kind` and the unjudged forecast. */
export const MarketLoanAcceptedSchema = LoanAcceptedSchema.extend({
  kind: LoanKindSchema.optional(),
  forecast: LoanForecastSchema.nullable().optional()
});
export type MarketLoanAccepted = z.infer<typeof MarketLoanAcceptedSchema>;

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
  loanNotFound: "banking.loan_not_found",
  /** Round 12 (M-d): market loans. */
  bankNotFound: "banking.bank_not_found",
  invalidForecast: "banking.invalid_forecast",
  forecastPending: "banking.forecast_pending",
  marketCapacityExceeded: "banking.market_capacity_exceeded",
  noResultsYet: "banking.no_results_yet"
} as const;
export type BankingErrorCode = (typeof BANKING_ERRORS)[keyof typeof BANKING_ERRORS];

export interface LoanRequest {
  bankId: string;
  principal: number;
  termWeeks: number;
}

/** Round 12 (M-b): a market loan carries the player's structural-profit forecast for `today + 8`. */
export interface MarketLoanRequest extends LoanRequest {
  forecast: number;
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

/** Round 12 (M-d): the credit rating, the market capacity, the pending forecast and the last judgements. */
export function getRating(): Promise<CreditRating> {
  return httpGet("/banking/rating", CreditRatingSchema);
}

/** Round 12 (M-d): what a market loan would cost, no side effects. */
export function getMarketQuote({ bankId, principal, termWeeks }: LoanRequest): Promise<MarketQuote> {
  const query = new URLSearchParams({ bankId, principal: String(principal), termWeeks: String(termWeeks) });
  return httpGet(`/banking/market-quote?${query.toString()}`, MarketQuoteSchema);
}

/** Round 12 (M-d): `202` PENDING_DISBURSEMENT, disbursed through the wallet like an express loan. */
export function takeMarketLoan(request: MarketLoanRequest): Promise<MarketLoanAccepted> {
  return httpPost("/banking/market-loans", request, MarketLoanAcceptedSchema);
}
