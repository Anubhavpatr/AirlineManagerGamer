import { formatAmount } from "../../../shared/lib/format";
import { CabinLayout } from "../api/fleetApi";

/** Freighters (round 13 brief U-c): an aircraft carries passengers or cargo, never both. */
export interface MaybeFreighter {
  cargoTonnes?: number;
}

export function isFreighter(aircraft: MaybeFreighter): boolean {
  return (aircraft.cargoTonnes ?? 0) > 0;
}

/** "20 tonnes". */
export function cargoText(aircraft: MaybeFreighter): string {
  const tonnes = aircraft.cargoTonnes ?? 0;
  return `${formatAmount(tonnes)} tonne${tonnes === 1 ? "" : "s"}`;
}

/** The only cabin a freighter may be ordered with; anything else is `fleet.invalid_cabin`. */
export const NO_CABIN: CabinLayout = { economy: 0, business: 0, first: 0 };
