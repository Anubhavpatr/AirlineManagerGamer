import { formatAmount } from "../../../shared/lib/format";
import { formatGameTime } from "../../home/model/gameClock";
import { Fares, SEAT_CLASSES, SeatClass } from "../api/operationsApi";

/**
 * Client copy of the fare rules (brief section B): a fare is a whole CASH amount in
 * `ref / 2 .. 2 × ref` (rounded inwards, decision 5); after a change the fares are locked until
 * `faresChangeableAt` (game time). The server stays the authority.
 */
export interface FareBounds {
  min: number;
  max: number;
}

export function fareBounds(reference: number): FareBounds {
  return { min: Math.ceil(reference / 2), max: Math.floor(reference * 2) };
}

export const CLASS_LABELS: Record<SeatClass, string> = { economy: "Economy", business: "Business", first: "First" };

/** What the player typed, per class. */
export type FareDraft = Record<SeatClass, string>;

export function draftOf(fares: Fares): FareDraft {
  return { economy: String(fares.economy), business: String(fares.business), first: String(fares.first) };
}

/** Null when `text` is an allowed fare for this reference, else why not. */
export function fareError(text: string, reference: number): string | null {
  const { min, max } = fareBounds(reference);
  const trimmed = text.trim();
  if (trimmed === "") return "Enter a fare.";
  const value = Number(trimmed);
  if (!Number.isInteger(value)) return "Enter a whole amount.";
  if (value < min || value > max) return `Between ${formatAmount(min)} and ${formatAmount(max)}.`;
  return null;
}

export type FareErrors = Partial<Record<SeatClass, string>>;

export function draftErrors(draft: FareDraft, reference: Fares): FareErrors {
  const errors: FareErrors = {};
  for (const c of SEAT_CLASSES) {
    const error = fareError(draft[c], reference[c]);
    if (error) errors[c] = error;
  }
  return errors;
}

/** The draft as fares, or null when any class is not allowed. */
export function faresOf(draft: FareDraft, reference: Fares): Fares | null {
  if (Object.keys(draftErrors(draft, reference)).length > 0) return null;
  return { economy: Number(draft.economy), business: Number(draft.business), first: Number(draft.first) };
}

export function sameFares(a: Fares, b: Fares): boolean {
  return SEAT_CLASSES.every((c) => a[c] === b[c]);
}

/**
 * Whether the fares may change at game time `gameNow`. No lock, or an unknown game clock (the
 * server's 409 then decides, decision 4), counts as changeable.
 */
export function faresChangeable(changeableAt: string | null, gameNow: Date | null): boolean {
  if (changeableAt === null || gameNow === null) return true;
  const at = Date.parse(changeableAt);
  return Number.isNaN(at) || gameNow.getTime() >= at;
}

/** "Next fare change possible at 06:00 AM Tue 13/12/2066 (game time)." */
export function cooldownText(changeableAt: string): string {
  const at = new Date(changeableAt);
  const when = Number.isNaN(at.getTime()) ? changeableAt : formatGameTime(at);
  return `Next fare change possible at ${when} (game time).`;
}

/** Home's game clock as last read: game time `now` at real time `receivedAt` (ms), running `speed` × faster. */
export interface GameClockReading {
  now: string;
  speed: number;
  receivedAt: number;
}

/** Game time at real time `realNow` (ms), or null without a clock. */
export function gameNowAt(clock: GameClockReading | null, realNow: number): Date | null {
  if (!clock) return null;
  return new Date(Date.parse(clock.now) + (realNow - clock.receivedAt) * clock.speed);
}

/** The real time (ms) at which game time reaches `gameInstant`, or null when unknown. */
export function realTimeOf(clock: GameClockReading | null, gameInstant: string | null): number | null {
  if (!clock || gameInstant === null || clock.speed <= 0) return null;
  const at = Date.parse(gameInstant);
  const now = Date.parse(clock.now);
  if (Number.isNaN(at) || Number.isNaN(now)) return null;
  return clock.receivedAt + (at - now) / clock.speed;
}
