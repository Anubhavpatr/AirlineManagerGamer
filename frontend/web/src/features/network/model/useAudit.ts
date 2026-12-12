import { useCallback, useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { DEFAULT_POLL, PollTuning, usePollUntilSettled } from "../../../shared/query/usePollUntilSettled";
import { homeKeys } from "../../home/model/queryKeys";
import { Audit, getAudit, listAudits, requestAudit } from "../api/networkApi";
import { networkKeys } from "./queryKeys";

export interface AuditState {
  /** Past audits of the pair are still loading. */
  loading: boolean;
  /** The audit the panel follows: the newest of the pair, or the one just requested. */
  current: Audit | null;
  /** The newest COMPLETED audit of the pair (may be older than `current`). */
  latestResult: Audit | null;
  /** The server's cost of the newest audit of this pair, for the confirmation before paying again. */
  lastCost: number | null;
  /** Polling gave up while `current` was still PENDING_PAYMENT. */
  slow: boolean;
  requesting: boolean;
  error: ApiError | null;
}

export interface UseAudit extends AuditState {
  request: () => Promise<void>;
  recheck: () => void;
}

const NO_AUDITS: Audit[] = [];

/** The pair's audits (newest first) with `audit` put in, replacing an older copy of it. */
function withAudit(audits: Audit[] | undefined, audit: Audit): Audit[] {
  const list = audits ?? [];
  return list.some((a) => a.auditId === audit.auditId) ? list.map((a) => (a.auditId === audit.auditId ? audit : a)) : [audit, ...list];
}

/**
 * Audits of one pair (hub → destination): the past ones (`useQuery`, a failure reads as "none":
 * the panel still offers an audit), requesting a new one (`useMutation`, 202), and the newest
 * audit polled (`GET /audits/{id}`, `usePollUntilSettled`) while PENDING_PAYMENT, with one read
 * for an audit accepted as already settled (its result comes with the read). Every read is
 * written into the pair's list. Changing the pair stops any polling.
 */
export function useAudit(from: string | null, to: string | null, poll: PollTuning = DEFAULT_POLL): UseAudit {
  const queryClient = useQueryClient();
  const pair = from && to ? { from, to } : null;
  const historyKey = networkKeys.audits.list(from ?? "", to ?? "");
  const history = useQuery({ queryKey: historyKey, queryFn: () => listAudits(from!, to!), enabled: pair !== null });
  const audits = pair ? (history.data ?? NO_AUDITS) : NO_AUDITS;

  const current = audits[0] ?? null;
  const latestResult = audits.find((a) => a.status === "COMPLETED") ?? null;
  /** An audit accepted as settled, still to be read once. */
  const [unread, setUnread] = useState<string | null>(null);

  const mutation = useMutation({
    mutationFn: (p: { from: string; to: string }) => requestAudit(p),
    onSuccess: (accepted, p) => {
      const pending: Audit = {
        auditId: accepted.auditId,
        from: p.from,
        to: p.to,
        status: accepted.status,
        cost: accepted.cost,
        cancelReason: null,
        requestedAt: new Date().toISOString(),
        completedAt: null,
        result: null
      };
      queryClient.setQueryData<Audit[]>(networkKeys.audits.list(p.from, p.to), (list) => withAudit(list, pending));
      void queryClient.invalidateQueries({ queryKey: networkKeys.audits.list(p.from, p.to), refetchType: "none" });
      void queryClient.invalidateQueries({ queryKey: homeKeys.all }); // the fee leaves the wallet
      if (accepted.status !== "PENDING_PAYMENT") setUnread(accepted.auditId);
    }
  });

  const { reset } = mutation;
  useEffect(() => {
    reset(); // another pair: the last request's error and spinner no longer apply
    setUnread(null);
  }, [from, to, reset]);

  const followed = current && (current.status === "PENDING_PAYMENT" || current.auditId === unread) ? current.auditId : null;
  const polling = usePollUntilSettled<Audit>({
    ids: followed ? [followed] : [],
    queryKey: networkKeys.audits.detail,
    read: getAudit,
    isSettled: (a) => a.status !== "PENDING_PAYMENT",
    seed: () => current,
    onRead: (audit) => {
      queryClient.setQueryData<Audit[]>(networkKeys.audits.list(audit.from, audit.to), (list) => withAudit(list, audit));
      if (audit.status !== "PENDING_PAYMENT") setUnread((u) => (u === audit.auditId ? null : u));
    },
    poll
  });

  const { mutateAsync } = mutation;
  const request = useCallback(async () => {
    if (!from || !to) return;
    await mutateAsync({ from, to }).catch(() => {}); // the error is in the state
  }, [from, to, mutateAsync]);

  const { recheck: recheckId } = polling;
  const recheck = useCallback(() => {
    if (followed) recheckId(followed);
  }, [followed, recheckId]);

  return {
    loading: pair !== null && history.isPending,
    current,
    latestResult,
    lastCost: current?.cost ?? null,
    slow: followed !== null && polling.slow.has(followed),
    requesting: mutation.isPending,
    error: mutation.error ? toApiError(mutation.error, "Could not request the audit.") : null,
    request,
    recheck
  };
}
