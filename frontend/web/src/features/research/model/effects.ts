import { formatAmount } from "../../../shared/lib/format";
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
      return "Unlocks the cargo option (cargo flights come later)";
    case "CHARACTERISTIC_POINTS":
      return value !== null ? `${formatAmount(value)} characteristic points` : "Characteristic points";
    default:
      return "Another improvement";
  }
}

/** Every effect of a research, one sentence each; "No direct effect" for none. */
export function effectsText(effects: readonly ResearchEffect[]): string[] {
  return effects.length === 0 ? ["No direct effect"] : effects.map(effectText);
}
