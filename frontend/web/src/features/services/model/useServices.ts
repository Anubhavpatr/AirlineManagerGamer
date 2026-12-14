import { useCallback } from "react";
import { useMutation, useMutationState, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { homeKeys } from "../../home/model/queryKeys";
import { operationsKeys } from "../../operations/model/queryKeys";
import { Loadable } from "../../operations/model/useOperations";
import { changeService, getServiceCatalogue, getServices, SERVICES_ERRORS, ServiceCatalogueEntry, Services } from "../api/servicesApi";
import { servicesKeys, servicesMutations } from "./queryKeys";

function loadable<T>(query: { isPending: boolean; isError: boolean; data: T | undefined; error: unknown; refetch: () => unknown }, fallback: string): Loadable<T> {
  if (query.isPending) return { status: "loading" };
  if (query.isError || query.data === undefined) return { status: "error", error: toApiError(query.error, fallback), reload: () => void query.refetch() };
  return { status: "ready", data: query.data };
}

/** The player's services (a read model: re-read on mount and on window focus). */
export function useServices(): Loadable<Services> {
  const query = useQuery({ queryKey: servicesKeys.overview(), queryFn: () => getServices(), staleTime: STALE_TIME.live, refetchOnWindowFocus: true });
  return loadable(query, "Could not load your services.");
}

/** The static catalogue, for the per-setting preview: read once per session. */
export function useServiceCatalogue(): Loadable<ServiceCatalogueEntry[]> {
  const query = useQuery({ queryKey: servicesKeys.catalogue(), queryFn: () => getServiceCatalogue(), staleTime: Infinity, gcTime: Infinity });
  return loadable(query, "Could not load the services catalogue.");
}

export interface UseChangeService {
  /** Resolves to the server's rejection, or null once saved. */
  change: (serviceId: string, setting: number) => Promise<ApiError | null>;
  /** Services with a change in flight. */
  saving: ReadonlySet<string>;
}

interface Change {
  serviceId: string;
  setting: number;
}

/** Codes after which our copy is stale: the services are read again. */
const STALE_CODES: ReadonlySet<string> = new Set([SERVICES_ERRORS.changeCooldown, SERVICES_ERRORS.settingLocked, SERVICES_ERRORS.unknownService]);

/**
 * `PUT /api/operations/services/{serviceId}`. The 200 replaces the services in the cache; the
 * characteristics (their services part) and Home are invalidated (brief Part 3).
 */
export function useChangeService(): UseChangeService {
  const queryClient = useQueryClient();
  const { mutateAsync } = useMutation({
    mutationKey: servicesMutations.change,
    mutationFn: ({ serviceId, setting }: Change) => changeService(serviceId, setting),
    onSuccess: (services) => {
      queryClient.setQueryData(servicesKeys.overview(), services);
      void queryClient.invalidateQueries({ queryKey: servicesKeys.overview(), refetchType: "none" });
      void queryClient.invalidateQueries({ queryKey: operationsKeys.characteristics() });
      void queryClient.invalidateQueries({ queryKey: homeKeys.all });
    },
    onError: (error) => {
      if (error instanceof ApiError && STALE_CODES.has(error.code)) void queryClient.invalidateQueries({ queryKey: servicesKeys.overview() });
    }
  });
  const inFlight = useMutationState({
    filters: { mutationKey: servicesMutations.change, status: "pending" },
    select: (mutation) => (mutation.state.variables as Change | undefined)?.serviceId
  });
  const change = useCallback(
    (serviceId: string, setting: number) =>
      mutateAsync({ serviceId, setting }).then(
        () => null,
        (error: unknown) => toApiError(error, "Could not change the service.")
      ),
    [mutateAsync]
  );
  return { change, saving: new Set(inFlight.filter((id): id is string => id !== undefined)) };
}
