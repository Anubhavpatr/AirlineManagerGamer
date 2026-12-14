import { ApiError } from "../../../shared/api/ApiError";
import { AircraftModel, AircraftStatus, FLEET_ERRORS, FleetErrorCode } from "../api/fleetApi";

/**
 * Why a locked model cannot be ordered (round 8): the same sentence on the disabled Buy button and
 * for the server's `fleet.model_locked`. `researchName` is null when the research is not known.
 */
export function lockedModelText(researchName: string | null): string {
  return researchName ? `Locked: finish the research ${researchName} to order this model.` : "Locked: finish its research to order this model.";
}

/** A model the player cannot order yet. */
export function isModelLocked(model: Pick<AircraftModel, "locked">): boolean {
  return model.locked === true;
}

/**
 * Player-facing words for fleet. Every fleet.* code of the contract has a sentence here (the one
 * place to change them); unknown codes fall back to the server's detail.
 */
export const FLEET_ERROR_MESSAGES: Readonly<Record<FleetErrorCode, string>> = {
  [FLEET_ERRORS.modelNotFound]: "This aircraft model is no longer in the catalogue. Pick another one.",
  [FLEET_ERRORS.aircraftNotFound]: "This aircraft is not in your fleet any more.",
  [FLEET_ERRORS.invalidCabin]: "These seats do not fit the cabin. Check the seat limits and the cabin space left.",
  [FLEET_ERRORS.outOfRange]: "This route is longer than the aircraft can fly.",
  [FLEET_ERRORS.runwayTooShort]: "A runway on this route is too short for this aircraft.",
  [FLEET_ERRORS.weeklyHoursExceeded]: "That many round trips do not fit in one week. Lower the weekly rotations.",
  [FLEET_ERRORS.routeNotActive]: "This route is not active any more. Pick another route.",
  [FLEET_ERRORS.aircraftNotInService]: "Only aircraft in service can do this. The order may still be waiting for payment or was cancelled.",
  [FLEET_ERRORS.aircraftWornOut]: "The aircraft is too worn to fly. Run a Check A or Check D first.",
  [FLEET_ERRORS.paymentPending]: "A payment for this aircraft is still being processed. Try again once it has settled.",
  [FLEET_ERRORS.checkNotNeeded]: "The aircraft is barely worn, so no check is needed yet.",
  [FLEET_ERRORS.aircraftAssigned]: "The aircraft flies a route. Unassign it before selling it.",
  [FLEET_ERRORS.saleValueChanged]: "The sale value has changed since you looked. Check the new value and confirm again.",
  [FLEET_ERRORS.scheduleOverlap]: "Two round trips in this week overlap. Move or remove one of them.",
  [FLEET_ERRORS.invalidSchedule]: "The week needs at least one departure.",
  [FLEET_ERRORS.modelLocked]: lockedModelText(null),
  [FLEET_ERRORS.invalidQuantity]: "Order between 1 and 10 aircraft at a time.",
  [FLEET_ERRORS.orderNotFound]: "This order could not be found."
};

const OTHER_MESSAGES: Readonly<Record<string, string>> = {
  "network.unreachable": "The server could not be reached. Check your connection and try again."
};

export function errorMessage(error: ApiError): string {
  return (FLEET_ERROR_MESSAGES as Record<string, string>)[error.code] ?? OTHER_MESSAGES[error.code] ?? error.detail;
}

const CANCEL_REASONS: Readonly<Record<string, string>> = {
  "wallet.insufficient_funds": "Not enough cash to pay for the aircraft.",
  "fleet.payment_timeout": "The payment was not confirmed in time."
};

/** A cancelled order's reason in plain words; unknown or missing reasons get a generic sentence. */
export function cancelReasonText(reason: string | null): string {
  return (reason && CANCEL_REASONS[reason]) || "The order was cancelled.";
}

export const STATUS_LABELS: Readonly<Record<AircraftStatus, string>> = {
  PENDING_PAYMENT: "Awaiting payment",
  IN_DELIVERY: "In delivery",
  IN_SERVICE: "In service",
  CANCELLED: "Cancelled",
  SOLD: "Sold"
};

/** Wear limits from the brief: at 80 % the aircraft cannot fly a route, at 100 % it is grounded. */
export const WEAR_NO_TAKEOFF = 80;

export type WearLevel = "good" | "fair" | "high" | "grounded";

export function wearLevel(percent: number): WearLevel {
  if (percent >= 100) return "grounded";
  if (percent >= WEAR_NO_TAKEOFF) return "high";
  if (percent >= 50) return "fair";
  return "good";
}

export const WEAR_LABELS: Readonly<Record<WearLevel, string>> = {
  good: "Good condition",
  fair: "Showing wear",
  high: "Too worn to fly",
  grounded: "Grounded"
};

const AGE_BANDS = ["Like new", "Young", "Mid-life", "Ageing", "Old"];

/** Age band 1..5 in words, e.g. "Young (band 2 of 5)". */
export function ageBandText(band: number): string {
  const name = AGE_BANDS[Math.min(Math.max(band, 1), 5) - 1];
  return `${name} (band ${band} of 5)`;
}

/** Short-, medium- or long-haul, from the model's range. The bounds are ours (display only). */
export function haulClass(model: Pick<AircraftModel, "rangeKm">): string {
  if (model.rangeKm < 3_000) return "Short-haul";
  if (model.rangeKm < 7_000) return "Medium-haul";
  return "Long-haul";
}

/** The model's category as a runway requirement. */
export function runwayText(model: Pick<AircraftModel, "category">): string {
  return model.category <= 1 ? "Lands on any runway" : `Needs runway category ${model.category} or higher at both airports`;
}
