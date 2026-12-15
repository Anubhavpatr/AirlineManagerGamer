import { useCallback } from "react";
import { QueryClient, useMutation, useMutationState, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { homeKeys } from "../../home/model/queryKeys";
import { operationsKeys } from "../../operations/model/queryKeys";
import { Loadable } from "../../operations/model/useOperations";
import {
  CARGO_ERRORS,
  CargoDay,
  CargoOverview,
  CargoServices,
  changeCargoService,
  getCargo,
  getCargoServices,
  listCargoResults,
  setCargoRate
} from "../api/cargoApi";
import { cargoKeys, cargoMutations } from "./queryKeys";

/** Game days in the results table. */
export const RESULT_DAYS = 7;

/** Cargo reads are read models without polling: re-read on mount and on window focus. */
const READ = { staleTime: STALE_TIME.live, refetchOnWindowFocus: true } as const;

function loadable<T>(query: { isPending: boolean; isError: boolean; data: T | undefined; error: unknown; refetch: () => unknown }, fallback: string): Loadable<T> {
  if (query.isPending) return { status: "loading" };
  if (query.isError || query.data === undefined) return { status: "error", error: toApiError(query.error, fallback), reload: () => void query.refetch() };
  return { status: "ready", data: query.data };
}

export function useCargoOverview(): Loadable<CargoOverview> {
  return loadable(useQuery({ queryKey: cargoKeys.overview(), queryFn: () => getCargo(), ...READ }), "Could not load your cargo.");
}

export function useCargoServices(): Loadable<CargoServices> {
  return loadable(useQuery({ queryKey: cargoKeys.services(), queryFn: () => getCargoServices(), ...READ }), "Could not load your cargo services.");
}

export function useCargoResults(days = RESULT_DAYS): Loadable<CargoDay[]> {
  return loadable(useQuery({ queryKey: cargoKeys.results(days), queryFn: () => listCargoResults(days), ...READ }), "Could not load the cargo results.");
}

/** Codes after which our copy is stale: the overview and the services are read again. */
const STALE_CODES: ReadonlySet<string> = new Set([
  CARGO_ERRORS.notUnlocked,
  CARGO_ERRORS.routeNotFound,
  CARGO_ERRORS.rateChangeCooldown,
  CARGO_ERRORS.unknownService,
  CARGO_ERRORS.settingLocked,
  CARGO_ERRORS.serviceChangeCooldown
]);

function rereadIfStale(queryClient: QueryClient, error: unknown) {
  if (!(error instanceof ApiError) || !STALE_CODES.has(error.code)) return;
  void queryClient.invalidateQueries({ queryKey: cargoKeys.overview() });
  void queryClient.invalidateQueries({ queryKey: cargoKeys.services() });
}

function invalidateOthers(queryClient: QueryClient) {
  void queryClient.invalidateQueries({ queryKey: operationsKeys.characteristics() });
  void queryClient.invalidateQueries({ queryKey: homeKeys.all });
}

interface RateChange {
  routeId: string;
  rate: number;
}

export interface UseSetCargoRate {
  /** Resolves to the server's rejection, or null once saved. */
  save: (routeId: string, rate: number) => Promise<ApiError | null>;
  /** Routes with a rate change in flight. */
  saving: ReadonlySet<string>;
}

/** `PUT /cargo/routes/{id}/rate`. The answer replaces the route's row; the rest is invalidated (decision 7). */
export function useSetCargoRate(): UseSetCargoRate {
  const queryClient = useQueryClient();
  const { mutateAsync } = useMutation({
    mutationKey: cargoMutations.setRate,
    mutationFn: ({ routeId, rate }: RateChange) => setCargoRate(routeId, rate),
    onSuccess: (route) => {
      queryClient.setQueryData<CargoOverview>(cargoKeys.overview(), (old) =>
        old ? { ...old, routes: old.routes.map((r) => (r.routeId === route.routeId ? route : r)) } : old
      );
      void queryClient.invalidateQueries({ queryKey: cargoKeys.overview(), refetchType: "none" });
      void queryClient.invalidateQueries({ queryKey: cargoKeys.services() });
      invalidateOthers(queryClient);
    },
    onError: (error) => rereadIfStale(queryClient, error)
  });
  const inFlight = useMutationState({
    filters: { mutationKey: cargoMutations.setRate, status: "pending" },
    select: (m) => (m.state.variables as RateChange | undefined)?.routeId
  });
  const save = useCallback(
    (routeId: string, rate: number) =>
      mutateAsync({ routeId, rate }).then(
        () => null,
        (error: unknown) => toApiError(error, "Could not change the cargo rate.")
      ),
    [mutateAsync]
  );
  return { save, saving: new Set(inFlight.filter((id): id is string => id !== undefined)) };
}

interface ServiceChange {
  serviceId: string;
  setting: number;
}

export interface UseChangeCargoService {
  /** Resolves to the server's rejection, or null once saved. */
  change: (serviceId: string, setting: number) => Promise<ApiError | null>;
  /** Services with a change in flight. */
  saving: ReadonlySet<string>;
}

/** `PUT /cargo/services/{id}`. The answer replaces the services; the overview (characteristics, penalty) is re-read. */
export function useChangeCargoService(): UseChangeCargoService {
  const queryClient = useQueryClient();
  const { mutateAsync } = useMutation({
    mutationKey: cargoMutations.changeService,
    mutationFn: ({ serviceId, setting }: ServiceChange) => changeCargoService(serviceId, setting),
    onSuccess: (services) => {
      queryClient.setQueryData(cargoKeys.services(), services);
      void queryClient.invalidateQueries({ queryKey: cargoKeys.services(), refetchType: "none" });
      void queryClient.invalidateQueries({ queryKey: cargoKeys.overview() });
      invalidateOthers(queryClient);
    },
    onError: (error) => rereadIfStale(queryClient, error)
  });
  const inFlight = useMutationState({
    filters: { mutationKey: cargoMutations.changeService, status: "pending" },
    select: (m) => (m.state.variables as ServiceChange | undefined)?.serviceId
  });
  const change = useCallback(
    (serviceId: string, setting: number) =>
      mutateAsync({ serviceId, setting }).then(
        () => null,
        (error: unknown) => toApiError(error, "Could not change the cargo service.")
      ),
    [mutateAsync]
  );
  return { change, saving: new Set(inFlight.filter((id): id is string => id !== undefined)) };
}
