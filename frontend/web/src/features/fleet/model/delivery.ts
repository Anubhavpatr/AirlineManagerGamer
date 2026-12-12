import { Aircraft } from "../api/fleetApi";

/** Instant (ms) the aircraft is due, or null when the backend has not sent `deliveryDueAt`. */
export function dueAtMs(aircraft: Pick<Aircraft, "deliveryDueAt">): number | null {
  if (!aircraft.deliveryDueAt) return null;
  const at = Date.parse(aircraft.deliveryDueAt);
  return Number.isNaN(at) ? null : at;
}

/**
 * The delivery poll starts once the due time has passed (the delivery job then flips the status);
 * an aircraft without a due time is polled at once.
 */
export function isDeliveryDue(aircraft: Pick<Aircraft, "status" | "deliveryDueAt">, now: number): boolean {
  if (aircraft.status !== "IN_DELIVERY") return false;
  const due = dueAtMs(aircraft);
  return due === null || due <= now;
}

/** The earliest due time still in the future, to wake the page then; null if none. */
export function nextDueAt(aircraft: ReadonlyArray<Pick<Aircraft, "status" | "deliveryDueAt">>, now: number): number | null {
  let next: number | null = null;
  for (const a of aircraft) {
    if (a.status !== "IN_DELIVERY") continue;
    const due = dueAtMs(a);
    if (due !== null && due > now && (next === null || due < next)) next = due;
  }
  return next;
}

const pad = (n: number) => String(n).padStart(2, "0");

/** "9:58", "1:02:05" until due (rounded up to the second); "Arriving now…" once due. */
export function countdownText(dueAt: number, now: number): string {
  const left = Math.ceil((dueAt - now) / 1000);
  if (left <= 0) return "Arriving now…";
  const h = Math.floor(left / 3600);
  const m = Math.floor((left % 3600) / 60);
  const s = left % 60;
  return h > 0 ? `Arrives in ${h}:${pad(m)}:${pad(s)}` : `Arrives in ${m}:${pad(s)}`;
}

/** The same, for screen readers: "9 minutes 58 seconds". */
export function countdownLabel(dueAt: number, now: number): string {
  const left = Math.ceil((dueAt - now) / 1000);
  if (left <= 0) return "Arriving now";
  const h = Math.floor(left / 3600);
  const m = Math.floor((left % 3600) / 60);
  const s = left % 60;
  const parts = [h && `${h} hour${h === 1 ? "" : "s"}`, m && `${m} minute${m === 1 ? "" : "s"}`, s && `${s} second${s === 1 ? "" : "s"}`].filter(Boolean);
  return `Arrives in ${parts.join(" ")}`;
}
