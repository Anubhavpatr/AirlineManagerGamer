import { useQuery } from "@tanstack/react-query";
import { toApiError } from "../../../shared/api/ApiError";
import { useDebouncedValue } from "../../../shared/lib/useDebouncedValue";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { getOrderQuote, OrderQuote } from "../api/fleetApi";
import { errorMessage } from "./messages";
import { usesOrder } from "./orders";
import { orderKeys } from "./queryKeys";

export type OrderQuoteState =
  | { status: "none" }
  | { status: "loading" }
  | { status: "ready"; quote: OrderQuote }
  | { status: "error"; code: string; message: string };

/** Pause after the last change of the quantity before the quote is read. */
export const QUOTE_DEBOUNCE_MS = 300;

/**
 * The multiple-purchase quote (`GET /fleet/orders/quote`) for `quantity` aircraft, read only for an
 * allowed quantity above 1 (decision 9), once the input has settled. The discount cap moves only
 * with research, so an answer is fresh for a minute (`STALE_TIME.quote`).
 */
export function useOrderQuote(modelId: string, quantity: number | null, debounceMs = QUOTE_DEBOUNCE_MS): OrderQuoteState {
  const settled = useDebouncedValue(quantity, debounceMs);
  const wanted = settled !== null && usesOrder(settled) && settled === quantity;
  const query = useQuery({
    queryKey: orderKeys.quote(modelId, settled ?? 0),
    queryFn: () => getOrderQuote(modelId, settled!),
    enabled: wanted,
    staleTime: STALE_TIME.quote
  });
  if (quantity === null || !usesOrder(quantity)) return { status: "none" };
  if (!wanted) return { status: "loading" };
  if (query.data) return { status: "ready", quote: query.data };
  if (query.isError) {
    const error = toApiError(query.error, "Could not get a quote.");
    return { status: "error", code: error.code, message: errorMessage(error) };
  }
  return { status: "loading" };
}
