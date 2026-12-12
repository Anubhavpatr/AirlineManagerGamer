import { ResearchStatus } from "../api/researchApi";

/** The colour family of a status; the CSS maps each to our own palette, the label always says it in words too. */
export type ResearchTone = "muted" | "ready" | "pending" | "running" | "done";

export interface StatusView {
  label: string;
  tone: ResearchTone;
}

const VIEWS: Readonly<Record<ResearchStatus, StatusView>> = {
  LOCKED: { label: "Locked", tone: "muted" },
  AVAILABLE: { label: "Available", tone: "ready" },
  PAYMENT_PENDING: { label: "Awaiting payment", tone: "pending" },
  IN_PROGRESS: { label: "In progress", tone: "running" },
  DONE: { label: "Done", tone: "done" }
};

/** The status → label and colour rule of the tree. */
export function researchStatusView(status: ResearchStatus): StatusView {
  return VIEWS[status];
}

/** Waiting for the wallet or the completion job: the research is the player's one active research. */
export function isResearchActive(status: ResearchStatus): boolean {
  return status === "PAYMENT_PENDING" || status === "IN_PROGRESS";
}

/** The stop condition of the active research's poll: it is DONE, or a rejected debit put it back. */
export function isResearchSettled(status: ResearchStatus): boolean {
  return !isResearchActive(status);
}

export const TRACK_LABELS: Readonly<Record<string, string>> = {
  GENERAL: "General research",
  AIRCRAFT: "Aircraft research",
  CARGO: "Cargo research",
  SERVICES: "Services research"
};

/** "General research"; an unknown track gets its id in sentence case. */
export function trackLabel(track: string): string {
  return TRACK_LABELS[track] ?? `${track.charAt(0)}${track.slice(1).toLowerCase()} research`;
}

const TRACK_ORDER = ["GENERAL", "AIRCRAFT"];

/** Items grouped by track (General, Aircraft, then others by name) and by level, each in server order. */
export function groupTree<T extends { track: string; level: number }>(items: readonly T[]): Array<{ track: string; levels: Array<{ level: number; items: T[] }> }> {
  const tracks = new Map<string, Map<number, T[]>>();
  for (const item of items) {
    const levels = tracks.get(item.track) ?? new Map<number, T[]>();
    tracks.set(item.track, levels);
    const list = levels.get(item.level) ?? [];
    levels.set(item.level, list);
    list.push(item);
  }
  const rank = (t: string) => (TRACK_ORDER.includes(t) ? TRACK_ORDER.indexOf(t) : TRACK_ORDER.length);
  return [...tracks.entries()]
    .sort(([a], [b]) => rank(a) - rank(b) || a.localeCompare(b))
    .map(([track, levels]) => ({
      track,
      levels: [...levels.entries()].sort(([a], [b]) => a - b).map(([level, list]) => ({ level, items: list }))
    }));
}
