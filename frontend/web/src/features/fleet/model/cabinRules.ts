import { AircraftModel, CabinLayout } from "../api/fleetApi";

/**
 * Client copy of fleet-service's cabin rule (brief, "Domain model"): premium seats take more
 * cabin space. economy + 2·business + 3·first <= cabinUnits, business <= maxBusiness,
 * first <= maxFirst, all >= 0, total > 0. The server stays authoritative (`fleet.invalid_cabin`).
 */
export const SEAT_UNITS: Readonly<Record<keyof CabinLayout, number>> = { economy: 1, business: 2, first: 3 };

export type CabinClass = keyof CabinLayout;
export const CABIN_CLASSES: readonly CabinClass[] = ["economy", "business", "first"];

export type CabinLimits = Pick<AircraftModel, "cabinUnits" | "maxBusiness" | "maxFirst">;

export function unitsUsed(cabin: CabinLayout): number {
  return cabin.economy * SEAT_UNITS.economy + cabin.business * SEAT_UNITS.business + cabin.first * SEAT_UNITS.first;
}

export function unitsLeft(cabin: CabinLayout, limits: CabinLimits): number {
  return limits.cabinUnits - unitsUsed(cabin);
}

export function totalSeats(cabin: CabinLayout): number {
  return cabin.economy + cabin.business + cabin.first;
}

/** The class's own cap, ignoring the other classes (the slider's scale). */
export function classCap(cls: CabinClass, limits: CabinLimits): number {
  if (cls === "business") return Math.min(limits.maxBusiness, Math.floor(limits.cabinUnits / SEAT_UNITS.business));
  if (cls === "first") return Math.min(limits.maxFirst, Math.floor(limits.cabinUnits / SEAT_UNITS.first));
  return limits.cabinUnits;
}

/** Most seats of one class that still fit, given the seats of the other two classes. */
export function maxSeats(cls: CabinClass, cabin: CabinLayout, limits: CabinLimits): number {
  const othersUse = unitsUsed({ ...cabin, [cls]: 0 });
  const bySpace = Math.floor(Math.max(0, limits.cabinUnits - othersUse) / SEAT_UNITS[cls]);
  return Math.max(0, Math.min(classCap(cls, limits), bySpace));
}

/** Sets one class, clamped so the layout always stays within the rule. */
export function withSeats(cabin: CabinLayout, cls: CabinClass, requested: number, limits: CabinLimits): CabinLayout {
  const wanted = Number.isFinite(requested) ? Math.floor(requested) : 0;
  return { ...cabin, [cls]: Math.max(0, Math.min(wanted, maxSeats(cls, cabin, limits))) };
}

/** Every remaining unit as Economy seats. */
export function fillWithEconomy(cabin: CabinLayout, limits: CabinLimits): CabinLayout {
  return withSeats(cabin, "economy", Number.MAX_SAFE_INTEGER, limits);
}

/** A sensible start: all Economy. */
export function defaultCabin(limits: CabinLimits): CabinLayout {
  return { economy: limits.cabinUnits, business: 0, first: 0 };
}

/** The first broken rule in plain words, or null when the layout is valid. */
export function cabinProblem(cabin: CabinLayout, limits: CabinLimits): string | null {
  if (CABIN_CLASSES.some((cls) => !Number.isInteger(cabin[cls]) || cabin[cls] < 0)) return "Seat counts must be whole numbers, zero or more.";
  if (totalSeats(cabin) <= 0) return "Add at least one seat.";
  if (cabin.business > limits.maxBusiness) return `This model takes at most ${limits.maxBusiness} Business seats.`;
  if (cabin.first > limits.maxFirst) return `This model takes at most ${limits.maxFirst} First seats.`;
  const over = -unitsLeft(cabin, limits);
  if (over > 0) return `The seats need ${over} more cabin unit${over === 1 ? "" : "s"} than this model has.`;
  return null;
}
