import { useCallback, useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { toApiError } from "../../../shared/api/ApiError";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { getSaleQuote, SaleQuote } from "../api/fleetApi";
import { errorMessage } from "./messages";
import { fleetKeys } from "./queryKeys";

export type SaleQuoteState =
  | { status: "loading" }
  | { status: "ready"; quote: SaleQuote; refreshing: boolean }
  | { status: "error"; message: string };

export interface UseSaleQuote {
  state: SaleQuoteState;
  /** Reads the quote again (after `fleet.sale_value_changed`); resolves to the new quote, or null. */
  requote: () => Promise<SaleQuote | null>;
}

/**
 * What selling the aircraft would pay now (`GET …/sale-quote`), read while the sell dialog is open.
 * The value falls with age and wear, so it is re-read on every opening (`STALE_TIME.live`); the
 * confirm button stays disabled while that read runs, so it never offers an old value.
 */
export function useSaleQuote(aircraftId: string | null): UseSaleQuote {
  const query = useQuery({
    queryKey: fleetKeys.aircraft.saleQuote(aircraftId ?? ""),
    queryFn: () => getSaleQuote(aircraftId!),
    enabled: aircraftId !== null,
    staleTime: STALE_TIME.live
  });
  const { data, error, isError, isFetching, refetch } = query;

  const state = useMemo<SaleQuoteState>(() => {
    if (data) return { status: "ready", quote: data, refreshing: isFetching };
    if (isError && !isFetching) return { status: "error", message: errorMessage(toApiError(error, "Could not get a price for this aircraft.")) };
    return { status: "loading" };
  }, [data, error, isError, isFetching]);

  const requote = useCallback(async () => (await refetch()).data ?? null, [refetch]);
  return { state, requote };
}
