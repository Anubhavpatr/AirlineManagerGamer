import { ActiveResearch } from "../api/researchApi";

/** "45 s", "5 min", "1 h", "1 h 30 min". */
export function durationText(seconds: number): string {
  if (seconds < 60) return `${Math.max(0, Math.round(seconds))} s`;
  const minutes = Math.round(seconds / 60);
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  if (h === 0) return `${m} min`;
  return m === 0 ? `${h} h` : `${h} h ${m} min`;
}

/** Instant (ms) of an ISO string, or null when missing or unreadable. */
export function instantMs(iso: string | null | undefined): number | null {
  if (!iso) return null;
  const at = Date.parse(iso);
  return Number.isNaN(at) ? null : at;
}

const pad = (n: number) => String(n).padStart(2, "0");

/** "Completes in 4:59" or "1:02:05" (rounded up to the second); "Completing now…" once due. */
export function researchCountdownText(completesAt: number, now: number): string {
  const left = Math.ceil((completesAt - now) / 1000);
  if (left <= 0) return "Completing now…";
  const h = Math.floor(left / 3600);
  const m = Math.floor((left % 3600) / 60);
  const s = left % 60;
  return h > 0 ? `Completes in ${h}:${pad(m)}:${pad(s)}` : `Completes in ${m}:${pad(s)}`;
}

/** The same in words, for screen readers: "Completes in 4 minutes 59 seconds". */
export function researchCountdownLabel(completesAt: number, now: number): string {
  const left = Math.ceil((completesAt - now) / 1000);
  if (left <= 0) return "Completing now";
  const h = Math.floor(left / 3600);
  const m = Math.floor((left % 3600) / 60);
  const s = left % 60;
  const parts = [h && `${h} hour${h === 1 ? "" : "s"}`, m && `${m} minute${m === 1 ? "" : "s"}`, s && `${s} second${s === 1 ? "" : "s"}`].filter(Boolean);
  return `Completes in ${parts.join(" ")}`;
}

/**
 * What the page does about the active research (decision 5):
 * - `payment`: PAYMENT_PENDING, polled at once (DEFAULT_POLL) until the wallet answers;
 * - `countdown`: IN_PROGRESS before `completesAt`, nothing is read, a local clock ticks;
 * - `completion`: IN_PROGRESS at or after `completesAt` (or without it), polled (COMPLETION_POLL)
 *   until DONE, since the completion job runs every 15 s;
 * - `none`: no active research.
 */
export type ResearchPhase = "none" | "payment" | "countdown" | "completion";

export function researchPhase(active: Pick<ActiveResearch, "status" | "completesAt"> | null, now: number): ResearchPhase {
  if (!active) return "none";
  if (active.status === "PAYMENT_PENDING") return "payment";
  if (active.status !== "IN_PROGRESS") return "none";
  const due = instantMs(active.completesAt);
  return due !== null && due > now ? "countdown" : "completion";
}
