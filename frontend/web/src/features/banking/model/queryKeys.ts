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
  loanAction: ["banking", "loans", "action"] as const
};
