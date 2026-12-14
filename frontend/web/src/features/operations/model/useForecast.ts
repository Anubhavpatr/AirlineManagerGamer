import { useQuery } from "@tanstack/react-query";
import { toApiError } from "../../../shared/api/ApiError";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { Forecast, getForecast } from "../api/operationsApi";
import { forecastKeys } from "./queryKeys";
import { Loadable } from "./useOperations";

/** The structural forecast (round 12, brief M-c): read-only, re-read on mount and window focus. */
export function useForecast(): Loadable<Forecast> {
  const query = useQuery({ queryKey: forecastKeys.current(), queryFn: () => getForecast(), staleTime: STALE_TIME.live, refetchOnWindowFocus: true });
  if (query.isPending) return { status: "loading" };
  if (query.isError || query.data === undefined) return { status: "error", error: toApiError(query.error, "Could not load the forecast."), reload: () => void query.refetch() };
  return { status: "ready", data: query.data };
}
