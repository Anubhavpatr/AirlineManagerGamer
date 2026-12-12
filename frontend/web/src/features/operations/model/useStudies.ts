import { useCallback, useRef, useState } from "react";
import { useMutation, useMutationState, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { DEFAULT_POLL, PollTuning, usePollUntilSettled } from "../../../shared/query/usePollUntilSettled";
import { homeKeys } from "../../home/model/queryKeys";
import { Fares, getStudy, requestAudit, requestSimulation, Study, StudyAccepted, StudyKind } from "../api/operationsApi";
import { isStudySettled } from "./messages";
import { operationsKeys, operationsMutations } from "./queryKeys";

/** What a route card asks for: a simulation of fares, or an audit of the route's pair. */
export type StudyRequest = { routeId: string; kind: "SIMULATION"; fares: Fares } | { routeId: string; kind: "AUDIT"; from: string; to: string };

export interface RouteStudy {
  /** The study followed for the route: the one just requested (seeded from the 202), then each read. */
  study: Study | null;
  /** Polling gave up while the study was still waiting for payment. */
  slow: boolean;
  requesting: boolean;
  error: ApiError | null;
}

export interface UseStudies {
  of: (routeId: string) => RouteStudy;
  request: (request: StudyRequest) => Promise<void>;
  recheck: (routeId: string) => void;
}

function pendingStudy(accepted: StudyAccepted, kind: StudyKind): Study {
  return {
    studyId: accepted.studyId,
    kind,
    status: accepted.status,
    cost: accepted.cost,
    baseCost: accepted.baseCost,
    discountPercent: accepted.discountPercent,
    gameDay: null,
    ageGameDays: null,
    result: null
  };
}

/**
 * Paid simulations and audits (brief section B), one followed study per route card. A request
 * answers 202 with the fee; the study is then polled with `usePollUntilSettled` on
 * `GET /studies/{id}` until COMPLETED or CANCELLED (a study accepted as already settled still gets
 * one read, for its result). The fee leaves the wallet, so Home (which shows the wallet) is
 * invalidated on the 202 and again once the study settles (a cancelled study may be refunded).
 * Leaving the page stops the polling.
 */
export function useStudies(poll: PollTuning = DEFAULT_POLL): UseStudies {
  const queryClient = useQueryClient();
  /** routeId → the followed study's id. */
  const [followed, setFollowed] = useState<Record<string, string>>({});
  const [errors, setErrors] = useState<Record<string, ApiError>>({});
  /** The 202 of each study, its seed until the first read. */
  const accepted = useRef(new Map<string, Study>());
  /** Studies whose settlement was already passed on to Home. */
  const announced = useRef(new Set<string>());

  const { mutateAsync } = useMutation({
    mutationKey: operationsMutations.requestStudy,
    mutationFn: (r: StudyRequest) => (r.kind === "SIMULATION" ? requestSimulation(r.routeId, r.fares) : requestAudit({ from: r.from, to: r.to })),
    onSuccess: (answer, r) => {
      accepted.current.set(answer.studyId, pendingStudy(answer, r.kind));
      setFollowed((f) => ({ ...f, [r.routeId]: answer.studyId }));
      void queryClient.invalidateQueries({ queryKey: homeKeys.all }); // the fee leaves the wallet
    }
  });

  const requesting = useMutationState({
    filters: { mutationKey: operationsMutations.requestStudy, status: "pending" },
    select: (m) => (m.state.variables as StudyRequest | undefined)?.routeId
  });

  const ids = Object.values(followed);
  const polling = usePollUntilSettled<Study>({
    ids,
    queryKey: operationsKeys.studies.detail,
    read: getStudy,
    isSettled: (s) => isStudySettled(s.status),
    seed: (id) => accepted.current.get(id) ?? null,
    onRead: (study) => {
      if (!isStudySettled(study.status) || announced.current.has(study.studyId)) return;
      announced.current.add(study.studyId);
      void queryClient.invalidateQueries({ queryKey: homeKeys.all }); // wallet: fee kept or refunded
      void queryClient.invalidateQueries({ queryKey: operationsKeys.results.all, refetchType: "none" });
    },
    poll
  });

  const request = useCallback(
    async (r: StudyRequest) => {
      setErrors(({ [r.routeId]: _dropped, ...rest }) => rest);
      await mutateAsync(r).catch((error: unknown) => setErrors((e) => ({ ...e, [r.routeId]: toApiError(error, "Could not request the study.") })));
    },
    [mutateAsync]
  );

  const { recheck: recheckId } = polling;
  const recheck = useCallback(
    (routeId: string) => {
      const id = followed[routeId];
      if (id) recheckId(id);
    },
    [followed, recheckId]
  );

  const of = (routeId: string): RouteStudy => {
    const id = followed[routeId];
    const study = id ? (polling.values.get(id) ?? accepted.current.get(id) ?? null) : null;
    return {
      study,
      slow: id !== undefined && polling.slow.has(id) && study !== null && !isStudySettled(study.status),
      requesting: requesting.includes(routeId),
      error: errors[routeId] ?? null
    };
  };

  return { of, request, recheck };
}
