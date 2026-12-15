import { useCallback, useRef, useState } from "react";
import { QueryClient, useMutation, useMutationState, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { DEFAULT_POLL, PollTuning, usePollUntilSettled } from "../../../shared/query/usePollUntilSettled";
import { invalidateWallet } from "../../wallet/model/queryKeys";
import {
  BANKING_ERRORS,
  extendLoan,
  getLoan,
  listLoans,
  Loan,
  LoanAccepted,
  LoanRequest,
  MarketLoanAccepted,
  MarketLoanRequest,
  repayAll,
  repayLoan,
  shortenLoan,
  takeLoan,
  takeMarketLoan
} from "../api/bankingApi";
import { isLoanSettled, RepaymentWait } from "./loans";
import { bankingKeys, bankingMutations } from "./queryKeys";

export type LoansState = { status: "loading" } | { status: "error"; error: ApiError; reload: () => void } | { status: "ready"; loans: Loan[] };

export type LoanAction =
  | { kind: "repay"; loanId: string; amount: number }
  | { kind: "repayAll"; loanId: string }
  | { kind: "shorten"; loanId: string; weeks: number }
  | { kind: "extend"; loanId: string; weeks: number };

/** The answer of an extension: the loan as the server now has it, or the error. */
export type ExtendResult = { error: null; loan: Loan } | { error: ApiError; loan: null };

export interface UseLoans {
  state: LoansState;
  /** Loans whose poll gave up while still waiting ("Still processing"). */
  slow: ReadonlySet<string>;
  /** Loans waiting for the wallet (disbursement or a repayment). */
  waiting: ReadonlySet<string>;
  /** Loans with an action in flight. */
  busy: ReadonlySet<string>;
  taking: boolean;
  take: (request: LoanRequest) => Promise<ApiError | null>;
  /** Round 12: a market loan request in flight. */
  takingMarket: boolean;
  /** Round 12 (M-b): a market loan with its forecast; followed like an express loan. */
  takeMarket: (request: MarketLoanRequest) => Promise<ApiError | null>;
  act: (action: LoanAction) => Promise<ApiError | null>;
  /** Round 10 (brief B2): extend by whole weeks; 200 with the loan. */
  extend: (loanId: string, weeks: number) => Promise<ExtendResult>;
  recheck: (loanId: string) => void;
}

/** The 202 of a new loan as a loan, until its first read. */
export function pendingLoan(accepted: LoanAccepted | MarketLoanAccepted, request: LoanRequest | MarketLoanRequest): Loan {
  const market = "forecast" in request;
  const acceptedForecast = "forecast" in accepted ? accepted.forecast : undefined;
  return {
    ...(market ? { kind: "MARKET" as const, forecast: acceptedForecast ?? null } : {}),
    loanId: accepted.loanId,
    bankId: request.bankId,
    status: accepted.status,
    principal: accepted.principal,
    annualRateBp: accepted.annualRateBp,
    charges: accepted.charges,
    total: accepted.total,
    weeklyPayment: accepted.weeklyPayment,
    termWeeks: request.termWeeks,
    remaining: accepted.total,
    weeksLeft: request.termWeeks
  };
}

const upsert = (loans: Loan[] | undefined, loan: Loan): Loan[] | undefined => {
  if (!loans) return loans;
  return loans.some((l) => l.loanId === loan.loanId) ? loans.map((l) => (l.loanId === loan.loanId ? { ...l, ...loan } : l)) : [loan, ...loans];
};

/**
 * After a loan settled or changed: the list, that loan's detail, the banks (what they still lend),
 * the rating (round 12: the market outstanding) and the wallet.
 */
function invalidateAfterChange(queryClient: QueryClient, loanId: string) {
  void queryClient.invalidateQueries({ queryKey: bankingKeys.loans.list() });
  void queryClient.invalidateQueries({ queryKey: bankingKeys.loans.detail(loanId) });
  void queryClient.invalidateQueries({ queryKey: bankingKeys.banks.all });
  void queryClient.invalidateQueries({ queryKey: bankingKeys.rating() });
  invalidateWallet(queryClient);
}

/**
 * The player's loans (brief section B). A new loan answers 202 PENDING_DISBURSEMENT and is added
 * to the list at once; a repayment answers 202 and waits for the wallet. Both are polled with
 * `usePollUntilSettled` on `GET /loans/{id}` (stop condition `isLoanSettled`); each read replaces
 * the loan in the list; once settled the list, banks and wallet are invalidated. Loans found
 * PENDING_DISBURSEMENT on load are polled too. Shorten and extend (round 10) answer 200 with the
 * loan, written to the list; the list, the loan's detail, the banks and the wallet are then invalidated.
 */
export function useLoans(poll: PollTuning = DEFAULT_POLL): UseLoans {
  const queryClient = useQueryClient();
  const query = useQuery({ queryKey: bankingKeys.loans.list(), queryFn: () => listLoans() });
  /** loanId → what its repayment waits for; a followed new loan has no entry. */
  const waits = useRef(new Map<string, RepaymentWait>());
  const [followed, setFollowed] = useState<readonly string[]>([]);
  const seeds = useRef(new Map<string, Loan>());

  const loans = query.data ?? [];
  const pendingOnLoad = loans.filter((l) => l.status === "PENDING_DISBURSEMENT").map((l) => l.loanId);
  const ids = [...new Set([...followed, ...pendingOnLoad])];

  const stopFollowing = useCallback((loanId: string) => {
    waits.current.delete(loanId);
    setFollowed((f) => f.filter((id) => id !== loanId));
  }, []);

  const polling = usePollUntilSettled<Loan>({
    ids,
    queryKey: bankingKeys.loans.poll,
    read: getLoan,
    isSettled: (loan) => isLoanSettled(loan, waits.current.get(loan.loanId)),
    seed: (id) => seeds.current.get(id) ?? null,
    onRead: (loan) => {
      queryClient.setQueryData<Loan[]>(bankingKeys.loans.list(), (old) => upsert(old, loan));
      if (!isLoanSettled(loan, waits.current.get(loan.loanId))) return;
      stopFollowing(loan.loanId);
      invalidateAfterChange(queryClient, loan.loanId);
    },
    poll
  });

  const follow = (loanId: string) => setFollowed((f) => (f.includes(loanId) ? f : [...f, loanId]));

  const take = useMutation({
    mutationKey: bankingMutations.take,
    mutationFn: (request: LoanRequest) => takeLoan(request),
    onSuccess: (accepted, request) => {
      const loan = pendingLoan(accepted, request);
      seeds.current.set(loan.loanId, loan);
      queryClient.setQueryData<Loan[]>(bankingKeys.loans.list(), (old) => upsert(old, loan));
      follow(loan.loanId);
      void queryClient.invalidateQueries({ queryKey: bankingKeys.banks.all }); // less left to borrow
      invalidateWallet(queryClient);
    },
    onError: (error) => {
      if (error instanceof ApiError && error.code === "banking.defaulted") void queryClient.invalidateQueries({ queryKey: bankingKeys.loans.list() });
    }
  });
  const taking = useMutationState({ filters: { mutationKey: bankingMutations.take, status: "pending" } }).length > 0;

  /** Round 12 (Part 3): a market loan invalidates the loans, the rating, Home and the wallet. */
  const takeMarketMutation = useMutation({
    mutationKey: bankingMutations.takeMarket,
    mutationFn: (request: MarketLoanRequest) => takeMarketLoan(request),
    onSuccess: (accepted, request) => {
      const loan = pendingLoan(accepted, request);
      seeds.current.set(loan.loanId, loan);
      queryClient.setQueryData<Loan[]>(bankingKeys.loans.list(), (old) => upsert(old, loan));
      follow(loan.loanId);
      void queryClient.invalidateQueries({ queryKey: bankingKeys.loans.list() });
      void queryClient.invalidateQueries({ queryKey: bankingKeys.rating() });
      invalidateWallet(queryClient);
    },
    onError: (error) => {
      if (!(error instanceof ApiError)) return;
      if (error.code === BANKING_ERRORS.defaulted) void queryClient.invalidateQueries({ queryKey: bankingKeys.loans.list() });
      // The rating on screen is stale (a forecast pending elsewhere, or less capacity than shown).
      if (error.code === BANKING_ERRORS.forecastPending || error.code === BANKING_ERRORS.marketCapacityExceeded) void queryClient.invalidateQueries({ queryKey: bankingKeys.rating() });
    }
  });
  const takingMarket = useMutationState({ filters: { mutationKey: bankingMutations.takeMarket, status: "pending" } }).length > 0;

  const action = useMutation({
    mutationKey: bankingMutations.loanAction,
    mutationFn: async (a: LoanAction): Promise<Loan | null> => {
      if (a.kind === "shorten") return shortenLoan(a.loanId, a.weeks);
      if (a.kind === "extend") return extendLoan(a.loanId, a.weeks);
      await (a.kind === "repay" ? repayLoan(a.loanId, a.amount) : repayAll(a.loanId));
      return null;
    },
    onSuccess: (answer, a) => {
      if (answer) {
        queryClient.setQueryData<Loan[]>(bankingKeys.loans.list(), (old) => upsert(old, answer));
        invalidateAfterChange(queryClient, a.loanId);
        return;
      }
      const before = queryClient.getQueryData<Loan[]>(bankingKeys.loans.list())?.find((l) => l.loanId === a.loanId);
      waits.current.set(a.loanId, { remaining: before?.remaining ?? null });
      // Until the first read, the loan is known to wait for this payment.
      if (before) seeds.current.set(a.loanId, { ...before, paymentPending: true });
      follow(a.loanId);
      invalidateWallet(queryClient);
    },
    onError: (error, a) => {
      if (error instanceof ApiError && error.code === "banking.loan_not_found") {
        queryClient.setQueryData<Loan[]>(bankingKeys.loans.list(), (old) => old?.filter((l) => l.loanId !== a.loanId));
      }
      // The loan on screen is stale (no longer active, or a payment started elsewhere): re-read it.
      if (error instanceof ApiError && (error.code === BANKING_ERRORS.loanNotActive || error.code === BANKING_ERRORS.paymentPending)) {
        void queryClient.invalidateQueries({ queryKey: bankingKeys.loans.list() });
        void queryClient.invalidateQueries({ queryKey: bankingKeys.loans.detail(a.loanId) });
      }
    }
  });
  const busyIds = useMutationState({
    filters: { mutationKey: bankingMutations.loanAction, status: "pending" },
    select: (m) => (m.state.variables as LoanAction | undefined)?.loanId
  });

  const { mutateAsync: takeAsync } = take;
  const takeLoanCb = useCallback(
    async (request: LoanRequest) => {
      try {
        await takeAsync(request);
        return null;
      } catch (error) {
        return toApiError(error, "Could not take the loan.");
      }
    },
    [takeAsync]
  );

  const { mutateAsync: takeMarketAsync } = takeMarketMutation;
  const takeMarket = useCallback(
    async (request: MarketLoanRequest) => {
      try {
        await takeMarketAsync(request);
        return null;
      } catch (error) {
        return toApiError(error, "Could not take the market loan.");
      }
    },
    [takeMarketAsync]
  );

  const { mutateAsync: actAsync } = action;
  const act = useCallback(
    async (a: LoanAction) => {
      try {
        await actAsync(a);
        return null;
      } catch (error) {
        return toApiError(error, "Could not change the loan.");
      }
    },
    [actAsync]
  );

  const extend = useCallback(
    async (loanId: string, weeks: number): Promise<ExtendResult> => {
      try {
        const loan = await actAsync({ kind: "extend", loanId, weeks });
        if (!loan) throw new Error("extend answered without a loan");
        return { error: null, loan };
      } catch (error) {
        return { error: toApiError(error, "Could not extend the loan."), loan: null };
      }
    },
    [actAsync]
  );

  const waiting = new Set<string>();
  for (const id of ids) {
    const loan = polling.values.get(id) ?? loans.find((l) => l.loanId === id);
    if (!loan || !isLoanSettled(loan, waits.current.get(id))) waiting.add(id);
  }

  const { refetch } = query;
  const state: LoansState = query.data
    ? { status: "ready", loans: query.data }
    : query.isError && !query.isFetching
      ? { status: "error", error: toApiError(query.error, "Could not load your loans."), reload: () => void refetch() }
      : { status: "loading" };

  return {
    state,
    slow: new Set([...polling.slow].filter((id) => waiting.has(id))),
    waiting,
    busy: new Set(busyIds.filter((id): id is string => typeof id === "string")),
    taking,
    take: takeLoanCb,
    takingMarket,
    takeMarket,
    act,
    extend,
    recheck: polling.recheck
  };
}
