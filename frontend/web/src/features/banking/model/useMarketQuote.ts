import { useQuery } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { useDebouncedValue } from "../../../shared/lib/useDebouncedValue";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { getMarketQuote, LoanRequest, MarketQuote } from "../api/bankingApi";
import { bankingKeys } from "./queryKeys";
import { QUOTE_DEBOUNCE_MS } from "./useLoanQuote";

export type MarketQuoteState =
  | { status: "idle" }
  | { status: "loading" }
  | { status: "ready"; quote: MarketQuote }
  | { status: "error"; error: ApiError };

const sameRequest = (a: LoanRequest | null, b: LoanRequest | null) =>
  a === b || (a !== null && b !== null && a.bankId === b.bankId && a.principal === b.principal && a.termWeeks === b.termWeeks);

/**
 * The live quote of the market-loan form (round 12, `GET /banking/market-quote`, no side effects), as
 * `useLoanQuote`: asked `debounceMs` after the draft stops changing, cached per (bank, principal, term).
 * `request` is null while the draft is invalid. An answer for an older draft is never shown.
 */
export function useMarketQuote(request: LoanRequest | null, debounceMs = QUOTE_DEBOUNCE_MS): MarketQuoteState {
  const debounced = useDebouncedValue(request, debounceMs);
  const settled = request !== null && sameRequest(request, debounced);
  const query = useQuery({
    queryKey: debounced ? bankingKeys.marketQuote(debounced) : ["banking", "market-quote"],
    queryFn: () => getMarketQuote(debounced!),
    enabled: settled,
    staleTime: STALE_TIME.quote
  });
  if (request === null) return { status: "idle" };
  if (!settled) return { status: "loading" };
  if (query.data) return { status: "ready", quote: query.data };
  if (query.isError && !query.isFetching) return { status: "error", error: toApiError(query.error, "Could not quote this market loan.") };
  return { status: "loading" };
}
