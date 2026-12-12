/**
 * The weekly calendar's rules, as plain functions (brief round 6, section C). The server is the
 * authority: these give the player feedback while editing and draw the week.
 *
 * The week has 10,080 game minutes starting Monday 00:00. A departure is a minute of the week and
 * starts a block of `roundTripMinutes`; a block may wrap from Sunday into Monday.
 */

export const WEEK_MINUTES = 10_080;
export const DAY_MINUTES = 1_440;
export const HOUR_MINUTES = 60;
/** Clicks in the calendar snap to quarter hours (the API accepts any minute). */
export const SLOT_MINUTES = 15;
/** The utilisation target from the source: keep an aircraft busy at least 90 % of the week. */
export const UTILISATION_TARGET = 0.9;

export const DAY_NAMES = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"] as const;
export const DAY_SHORT = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"] as const;

/** Any integer into 0..10079. */
export function wrapMinute(minute: number): number {
  return ((Math.round(minute) % WEEK_MINUTES) + WEEK_MINUTES) % WEEK_MINUTES;
}

/** The nearest quarter hour, within the week (23:53 on Sunday snaps to Monday 00:00). */
export function snapToSlot(minute: number): number {
  return wrapMinute(Math.round(minute / SLOT_MINUTES) * SLOT_MINUTES);
}

/** A minute of the week from a day (0 = Monday) and a minute of that day. */
export function minuteOfWeek(day: number, minuteOfDay: number): number {
  return wrapMinute(day * DAY_MINUTES + minuteOfDay);
}

/** Whether two round trips of `length` minutes starting at `a` and `b` share any minute (modulo the week). */
export function blocksOverlap(a: number, b: number, length: number): boolean {
  if (length >= WEEK_MINUTES) return true;
  const forward = wrapMinute(b - a);
  const backward = wrapMinute(a - b);
  return forward < length || backward < length;
}

/** The departures that clash with `minute`, sorted. */
export function clashesWith(departures: readonly number[], minute: number, length: number): number[] {
  return departures.filter((d) => blocksOverlap(d, minute, length)).sort((x, y) => x - y);
}

/** Every departure that overlaps another one. */
export function overlapping(departures: readonly number[], length: number): Set<number> {
  const result = new Set<number>();
  departures.forEach((a, i) =>
    departures.forEach((b, j) => {
      if (i !== j && blocksOverlap(a, b, length)) result.add(a).add(b);
    })
  );
  return result;
}

export type AddResult = { ok: true; departures: number[] } | { ok: false; clashes: number[] };

/** Adds a departure (snapped to 15 min) unless it would overlap: the overlap is feedback for the player. */
export function addDeparture(departures: readonly number[], minute: number, length: number): AddResult {
  const at = snapToSlot(minute);
  const clashes = clashesWith(departures, at, length);
  if (clashes.length > 0) return { ok: false, clashes };
  return { ok: true, departures: sortDepartures([...departures, at]) };
}

export function removeDeparture(departures: readonly number[], minute: number): number[] {
  return departures.filter((d) => d !== minute);
}

export function sortDepartures(departures: readonly number[]): number[] {
  return [...new Set(departures)].sort((a, b) => a - b);
}

/**
 * "Fill the week": as many round trips as fit, back to back from Monday 00:00, at exact multiples
 * of the round trip. Same placement as the server's back-fill and the assignment endpoint.
 */
export function fillWeek(length: number): number[] {
  if (length <= 0) return [];
  const count = Math.floor(WEEK_MINUTES / length);
  return Array.from({ length: count }, (_, i) => i * length);
}

/** Share of the week flown, 0..1 (rotations × round trip / 10,080). */
export function utilisation(departureCount: number, length: number): number {
  return (departureCount * length) / WEEK_MINUTES;
}

/** The percentage shown: rounded down, so "90 %" is never shown in amber. */
export function utilisationPercent(fraction: number): number {
  return Math.floor(fraction * 100 + 1e-9);
}

export type UtilisationLevel = "good" | "low";

/** Green at 90 % or more (the source's advice), amber below. */
export function utilisationLevel(fraction: number): UtilisationLevel {
  return utilisationPercent(fraction) >= UTILISATION_TARGET * 100 ? "good" : "low";
}

const pad = (n: number) => String(n).padStart(2, "0");

/** "06:15" for a minute of the day. */
export function clockText(minuteOfDay: number): string {
  const m = ((minuteOfDay % DAY_MINUTES) + DAY_MINUTES) % DAY_MINUTES;
  return `${pad(Math.floor(m / HOUR_MINUTES))}:${pad(m % HOUR_MINUTES)}`;
}

/** "Monday 06:15" (or "Mon 06:15" when short). */
export function weekMinuteText(minute: number, short = false): string {
  const m = wrapMinute(minute);
  const day = Math.floor(m / DAY_MINUTES);
  return `${(short ? DAY_SHORT : DAY_NAMES)[day]} ${clockText(m % DAY_MINUTES)}`;
}

/** "Monday 06:15 to Monday 16:45" for the block that starts at `minute`. */
export function blockText(minute: number, length: number): string {
  return `${weekMinuteText(minute)} to ${weekMinuteText(minute + length)}`;
}

/** "10 h 30 min" for a duration. */
export function durationText(minutes: number): string {
  const h = Math.floor(minutes / HOUR_MINUTES);
  const m = minutes % HOUR_MINUTES;
  if (h === 0) return `${m} min`;
  return m === 0 ? `${h} h` : `${h} h ${m} min`;
}

/** The part of a block drawn in one day column. */
export interface BlockSegment {
  /** The departure the segment belongs to. */
  departure: number;
  /** 0 = Monday. */
  day: number;
  /** Minutes of the day, `start < end <= 1440`. */
  start: number;
  end: number;
  /** The segment holds the departure (the block's start). */
  isStart: boolean;
  /** The segment holds the block's end. */
  isEnd: boolean;
}

/**
 * Cuts a block into one segment per day it touches. A block that runs past Sunday 24:00 goes on
 * in Monday's column, so a wrapping block is drawn on both ends of the week.
 */
export function blockSegments(departure: number, length: number): BlockSegment[] {
  const segments: BlockSegment[] = [];
  const start = wrapMinute(departure);
  const total = Math.min(length, WEEK_MINUTES);
  let at = start;
  let left = total;
  while (left > 0) {
    const day = Math.floor(at / DAY_MINUTES);
    const from = at % DAY_MINUTES;
    const take = Math.min(left, DAY_MINUTES - from);
    segments.push({ departure: start, day, start: from, end: from + take, isStart: left === total, isEnd: left === take });
    left -= take;
    at = wrapMinute(at + take);
  }
  return segments;
}

/** Back to back from minute 0, as the server places `weeklyRotations` for an aircraft that has no departures yet. */
export function backToBack(count: number, length: number): number[] {
  return Array.from({ length: Math.max(0, count) }, (_, i) => i * length).filter((m) => m < WEEK_MINUTES);
}
