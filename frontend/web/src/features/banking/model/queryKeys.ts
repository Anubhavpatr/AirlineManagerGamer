import { LoanRequest } from "../api/bankingApi";

/**
 * Every React Query key and mutation key of the banking feature. Root first, then resource, then
 * kind, then parameters, so `bankingKeys.loans.all` invalidates the list, every detail and every poll.
 */
export const bankingKeys = {
  all: ["banking"] as const,
  banks: {
    all: ["banking", "banks"] as const,
    list: () => ["banking", "banks", "list"] as const
  },
  quotes: {
    all: ["banking", "quotes"] as const,
    quote: ({ bankId, principal, termWeeks }: LoanRequest) => ["banking", "quotes", bankId, principal, termWeeks] as const
  },
  /** Round 12: `GET /api/banking/rating` (rating, capacity, pending forecast, judgements). */
  rating: () => ["banking", "rating"] as const,
  /** Round 12: `GET /api/banking/market-quote` per (bank, principal, term). */
  marketQuote: ({ bankId, principal, termWeeks }: LoanRequest) => ["banking", "market-quote", bankId, principal, termWeeks] as const,
  loans: {
    all: ["banking", "loans"] as const,
    list: () => ["banking", "loans", "list"] as const,
    /** `GET /loans/{id}` with installments (the list's disclosure). */
    detail: (loanId: string) => ["banking", "loans", "detail", loanId] as const,
    /** The poll of a loan waiting for the wallet (disbursement or repayment). */
    poll: (loanId: string) => ["banking", "loans", "poll", loanId] as const
  }
};

/** Mutation keys, for `useMutationState` (a loan request or a loan action in flight). */
export const bankingMutations = {
  take: ["banking", "loans", "take"] as const,
  /** Round 12: a market loan request in flight. */
  takeMarket: ["banking", "loans", "take-market"] as const,
  loanAction: ["banking", "loans", "action"] as const
};
