import { useQuery } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { useDebouncedValue } from "../../../shared/lib/useDebouncedValue";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { getLoanQuote, LoanQuote, LoanRequest } from "../api/bankingApi";
import { bankingKeys } from "./queryKeys";

/** Wait this long after the last keystroke before asking for a quote. */
export const QUOTE_DEBOUNCE_MS = 400;

export type QuoteState =
  | { status: "idle" }
  | { status: "loading" }
  | { status: "ready"; quote: LoanQuote }
  | { status: "error"; error: ApiError };

const sameRequest = (a: LoanRequest | null, b: LoanRequest | null) =>
  a === b || (a !== null && b !== null && a.bankId === b.bankId && a.principal === b.principal && a.termWeeks === b.termWeeks);

/**
 * The live quote of the loan form (`GET /banking/quote`, no side effects): asked `debounceMs` after
 * the draft stops changing, cached per (bank, principal, term) for `STALE_TIME.quote`. `request` is
 * null while the draft is invalid (nothing is asked). An answer for an older draft is never shown.
 */
export function useLoanQuote(request: LoanRequest | null, debounceMs = QUOTE_DEBOUNCE_MS): QuoteState {
  const debounced = useDebouncedValue(request, debounceMs);
  const settled = request !== null && sameRequest(request, debounced);
  const query = useQuery({
    queryKey: debounced ? bankingKeys.quotes.quote(debounced) : bankingKeys.quotes.all,
    queryFn: () => getLoanQuote(debounced!),
    enabled: settled,
    staleTime: STALE_TIME.quote
  });
  if (request === null) return { status: "idle" };
  if (!settled) return { status: "loading" };
  if (query.data) return { status: "ready", quote: query.data };
  if (query.isError && !query.isFetching) return { status: "error", error: toApiError(query.error, "Could not quote this loan.") };
  return { status: "loading" };
}
