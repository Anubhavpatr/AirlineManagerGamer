import { useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { toApiError } from "../../../shared/api/ApiError";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { Aircraft, getAircraft } from "../api/fleetApi";
import { errorMessage } from "./messages";
import { fleetKeys } from "./queryKeys";
import { backToBack } from "./schedule";

export type AircraftScheduleState =
  | { status: "loading" }
  /** The backend does not send `roundTripMinutes` yet (or the aircraft is unassigned): no calendar. */
  | { status: "unavailable" }
  | { status: "ready"; routeId: string; departures: number[]; roundTripMinutes: number }
  | { status: "error"; message: string };

/** Calendar data from an aircraft read: departures, or the server's back-to-back placement when the field is missing. */
export function scheduleOf(aircraft: Aircraft): AircraftScheduleState {
  const round = aircraft.roundTripMinutes;
  if (!aircraft.assignment || !round) return { status: "unavailable" };
  const departures = aircraft.departures ?? backToBack(aircraft.assignment.weeklyRotations, round);
  return { status: "ready", routeId: aircraft.assignment.routeId, departures: [...departures].sort((a, b) => a - b), roundTripMinutes: round };
}

/**
 * The aircraft as the calendar needs it (`GET /aircraft/{id}`: departures, round trip), read while
 * the calendar is open. Saving writes the server's answer under the same key (`useFleet.schedule`).
 */
export function useAircraftSchedule(aircraftId: string | null): AircraftScheduleState {
  const { data, error, isError, isFetching } = useQuery({
    queryKey: fleetKeys.aircraft.schedule(aircraftId ?? ""),
    queryFn: () => getAircraft(aircraftId!),
    enabled: aircraftId !== null,
    staleTime: STALE_TIME.live
  });
  return useMemo<AircraftScheduleState>(() => {
    if (data) return scheduleOf(data);
    if (isError && !isFetching) return { status: "error", message: errorMessage(toApiError(error, "Could not load the schedule.")) };
    return { status: "loading" };
  }, [data, error, isError, isFetching]);
}
