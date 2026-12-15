import { formatAmount } from "../../../shared/lib/format";
import { cargoServiceLabel } from "../../cargo/model/rules";
import { ResearchEffect } from "../api/researchApi";

/** Bank ids of the brief (section B) in words; an unknown id is shown as it is. */
export const BANK_NAMES: Readonly<Record<string, string>> = {
  MINIBANK: "Minibank",
  HARBOUR: "Harbour Bank",
  NORTHLINE: "Northline Bank",
  SUMMIT: "Summit Bank",
  ATLAS: "Atlas Bank"
};

export function bankName(bankId: string): string {
  return BANK_NAMES[bankId] ?? bankId;
}

/** R$ a day added per lab level (brief section A, daily budget). */
export const BUDGET_PER_LAB_LEVEL = 100_000;

/** One effect in plain words; unknown kinds get a neutral sentence (consumers ignore unknown kinds). */
export function effectText(effect: ResearchEffect): string {
  const value = effect.value ?? null;
  switch (effect.kind) {
    case "BANK_UNLOCK":
      return `Unlocks ${effect.ref ? bankName(effect.ref) : "a new bank"} for loans`;
    case "AIRCRAFT_UNLOCK":
      return `Unlocks the ${effect.ref ?? "aircraft model"} in the aircraft catalogue`;
    case "AUDIT_DISCOUNT_PERCENT":
      return value !== null ? `Audits ${value} % cheaper in total` : "Cheaper audits";
    case "SIMULATION_DISCOUNT_PERCENT":
      return value !== null ? `Simulations ${value} % cheaper in total` : "Cheaper simulations";
    case "LAB_LEVEL":
      return value !== null
        ? `Laboratory level ${value}: +${formatAmount(BUDGET_PER_LAB_LEVEL)} R$ a day and a higher Lab limit`
        : "A higher laboratory level";
    case "CARGO_UNLOCKED":
      return "Unlocks cargo: freight rates, cargo services and the cargo research";
    case "CHARACTERISTIC_POINTS":
      return value !== null ? `${formatAmount(value)} characteristic points` : "Characteristic points";
    case "CARGO_SERVICE_UNLOCK":
      return cargoServiceUnlockText(effect.ref ?? null);
    case "HIRING_DISCOUNT_PERCENT":
      return value !== null ? `Hiring staff ${value} % cheaper in total` : "Cheaper hiring";
    case "TRAINING_DISCOUNT_PERCENT":
      return value !== null ? `Training staff ${value} % cheaper in total` : "Cheaper training";
    case "MANAGER_COVER_BONUS":
      return value !== null ? `Each manager covers ${value} more workers` : "Managers cover more workers";
    default:
      return "Another improvement";
  }
}

/** "COLD_CHAIN:PREMIUM" → "Unlocks the +2 setting of Cold chain" (round 13 brief U-a). */
function cargoServiceUnlockText(ref: string | null): string {
  const [serviceId, side] = (ref ?? "").split(":");
  if (!serviceId) return "Unlocks a cargo service setting";
  const setting = side === "PREMIUM" ? "+2 setting" : side === "BUDGET" ? "−2 setting" : "outer settings";
  return `Unlocks the ${setting} of ${cargoServiceLabel(serviceId)}`;
}

/** Every effect of a research, one sentence each; "No direct effect" for none. */
export function effectsText(effects: readonly ResearchEffect[]): string[] {
  return effects.length === 0 ? ["No direct effect"] : effects.map(effectText);
}
