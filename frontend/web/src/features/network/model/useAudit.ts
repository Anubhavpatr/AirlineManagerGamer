import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError } from "../../../shared/api/ApiError";
import { Audit, getAudit, listAudits, requestAudit } from "../api/networkApi";
import { DEFAULT_POLL, PollOptions } from "./pollRoute";
import { pollUntil } from "./pollUntil";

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

type PollTuning = Pick<PollOptions, "intervalMs" | "timeoutMs">;

const EMPTY: AuditState = { loading: false, current: null, latestResult: null, lastCost: null, slow: false, requesting: false, error: null };

function summarise(audits: Audit[]): Pick<AuditState, "current" | "latestResult" | "lastCost"> {
  const newest = audits[0] ?? null;
  return { current: newest, latestResult: audits.find((a) => a.status === "COMPLETED") ?? null, lastCost: newest?.cost ?? null };
}

/**
 * Audits of one pair (hub → destination): reads the past ones, requests a new one (202, then
 * `GET /audits/{id}` is polled until COMPLETED or CANCELLED, 1.5 s / 30 s as elsewhere), and
 * polls an audit still pending when the pair is opened. Changing the pair stops any polling.
 */
export function useAudit(from: string | null, to: string | null, poll: PollTuning = DEFAULT_POLL): UseAudit {
  const [state, setState] = useState<AuditState>(EMPTY);
  const [pollId, setPollId] = useState<{ id: string; round: number } | null>(null);
  const pair = useRef<string | null>(null);
  const { intervalMs, timeoutMs } = poll;

  useEffect(() => {
    const key = from && to ? `${from}-${to}` : null;
    pair.current = key;
    setPollId(null);
    if (!from || !to) {
      setState(EMPTY);
      return;
    }
    let cancelled = false;
    setState({ ...EMPTY, loading: true });
    listAudits(from, to)
      .then((audits) => {
        if (cancelled) return;
        const summary = summarise(audits);
        setState({ ...EMPTY, ...summary });
        if (summary.current?.status === "PENDING_PAYMENT") setPollId({ id: summary.current.auditId, round: 0 });
      })
      .catch(() => !cancelled && setState(EMPTY)); // history is a nicety: the panel still offers an audit
    return () => {
      cancelled = true;
    };
  }, [from, to]);

  useEffect(() => {
    if (!pollId) return;
    const controller = new AbortController();
    const onUpdate = (audit: Audit) =>
      setState((s) => ({
        ...s,
        current: audit,
        latestResult: audit.status === "COMPLETED" ? audit : s.latestResult
      }));
    pollUntil(() => getAudit(pollId.id), (a) => a.status !== "PENDING_PAYMENT", { intervalMs, timeoutMs, signal: controller.signal, onUpdate }).then(
      (outcome) => {
        if (outcome.kind === "timeout") setState((s) => ({ ...s, slow: true }));
      }
    );
    return () => controller.abort();
  }, [pollId, intervalMs, timeoutMs]);

  const request = useCallback(async () => {
    if (!from || !to) return;
    const key = pair.current;
    setState((s) => ({ ...s, requesting: true, error: null, slow: false }));
    try {
      const accepted = await requestAudit({ from, to });
      if (pair.current !== key) return;
      const pending: Audit = {
        auditId: accepted.auditId,
        from,
        to,
        status: accepted.status,
        cost: accepted.cost,
        cancelReason: null,
        requestedAt: new Date().toISOString(),
        completedAt: null,
        result: null
      };
      setState((s) => ({ ...s, requesting: false, current: pending, lastCost: accepted.cost }));
      if (accepted.status === "PENDING_PAYMENT") setPollId({ id: accepted.auditId, round: 0 });
      else setPollId({ id: accepted.auditId, round: -1 }); // settled already: one read for the result
    } catch (e) {
      if (pair.current !== key) return;
      const error = e instanceof ApiError ? e : new ApiError(0, "client.unexpected", "Could not request the audit.");
      setState((s) => ({ ...s, requesting: false, error }));
    }
  }, [from, to]);

  const recheck = useCallback(() => {
    setState((s) => ({ ...s, slow: false }));
    setPollId((p) => (p ? { ...p, round: p.round + 1 } : p));
  }, []);

  return { ...state, request, recheck };
}
