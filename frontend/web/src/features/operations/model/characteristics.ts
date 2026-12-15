import { ApiError } from "../../../shared/api/ApiError";
import { formatGameTime } from "../../home/model/gameClock";
import { Characteristic, CharacteristicBonuses, OPERATIONS_ERRORS } from "../api/operationsApi";

/** Plain rules of the characteristics panel (round 9, ADR 0032). The server stays the authority. */

export const CHARACTERISTIC_LABELS: Record<Characteristic, string> = {
  VALUE_FOR_MONEY: "Value for money",
  COMFORT: "Comfort",
  RELIABILITY: "Reliability",
  ONBOARD_EXPERIENCE: "On-board experience",
  EXTRAS: "Extras",
  SAFETY: "Safety"
};

export const VALUE_MIN = 0;
export const VALUE_MAX = 1000;

/** Colour band of a value (decision 11): below 400 poor, 400..599 average, 600 and up good. */
export type ValueTone = "poor" | "average" | "good";

export function valueTone(value: number): ValueTone {
  if (value < 400) return "poor";
  if (value < 600) return "average";
  return "good";
}

export const VALUE_TONE_LABELS: Record<ValueTone, string> = { poor: "poor", average: "average", good: "good" };

const percent = new Intl.NumberFormat("en-US", { maximumFractionDigits: 2 });

/** "+3.25 %", "−8 %", "0 %" (a real minus sign). */
export function signedPercent(value: number): string {
  if (value > 0) return `+${percent.format(value)} %`;
  if (value < 0) return `−${percent.format(-value)} %`;
  return "0 %";
}

const DEMAND_SCOPE: Record<Exclude<Characteristic, "EXTRAS" | "SAFETY">, { field: keyof CharacteristicBonuses; scope: string }> = {
  VALUE_FOR_MONEY: { field: "economyShortHaulPercent", scope: "economy demand on routes under 3,000 km" },
  COMFORT: { field: "premiumPercent", scope: "business and first demand" },
  RELIABILITY: { field: "economyBusinessPercent", scope: "economy and business demand" },
  ONBOARD_EXPERIENCE: { field: "longHaulPercent", scope: "demand on routes of 3,000 km or more" }
};

const cash = new Intl.NumberFormat("en-US", { maximumFractionDigits: 2 });

/** The bonus of a characteristic in words (decision 12). */
export function bonusText(characteristic: Characteristic, bonuses: CharacteristicBonuses): string {
  if (characteristic === "SAFETY") return "No bonus yet.";
  if (characteristic === "EXTRAS") {
    const extra = bonuses.extrasPerPassenger;
    return extra > 0 ? `+${cash.format(extra)} cash extra per passenger and leg.` : "No extra revenue (it starts above 500).";
  }
  const { field, scope } = DEMAND_SCOPE[characteristic];
  const value = bonuses[field];
  if (value === 0) return `No effect on ${scope}.`;
  return `${signedPercent(value)} ${scope}.`;
}

/** How the spending level moves flight costs: "Flight costs +5 %", "Flight costs unchanged". */
export function costEffectText(costPercent: number): string {
  return costPercent === 0 ? "Flight costs unchanged" : `Flight costs ${signedPercent(costPercent)}`;
}

export interface ResearchShare {
  points: number;
  /** 0..1 of the value that comes from research points. */
  share: number;
  text: string;
}

/** The research points behind a value (null for SAFETY, which takes none). */
export function researchShare(value: number, points: number | undefined): ResearchShare | null {
  if (points === undefined) return null;
  const share = value <= 0 ? 0 : Math.min(1, points / value);
  const text = points === 0 ? "No research points" : `${points} from research points (${Math.round(share * 100)} %)`;
  return { points, share, text };
}

export const SPENDING_MIN = -500;
export const SPENDING_MAX = 500;

/** Null when `text` is an allowed spending level, else why not. */
export function spendingError(text: string): string | null {
  const trimmed = text.trim();
  if (trimmed === "") return "Enter a level.";
  const value = Number(trimmed);
  if (!Number.isInteger(value)) return "Enter a whole number.";
  if (value < SPENDING_MIN || value > SPENDING_MAX) return "Between −500 and +500.";
  return null;
}

/** "+100", "−250", "0". */
export function signedLevel(level: number): string {
  return level > 0 ? `+${level}` : level < 0 ? `−${-level}` : "0";
}

/** "Next change possible at 00:00 AM Tue 13/12/2066 (game time)." */
export function spendingCooldownText(changeableAt: string): string {
  const at = new Date(changeableAt);
  const when = Number.isNaN(at.getTime()) ? changeableAt : formatGameTime(at);
  return `Next change possible at ${when} (game time).`;
}

/** The 409's `changeableAt` when the server sent one (ProblemDetail property), else null. */
export function cooldownFrom(error: ApiError): string | null {
  if (error.code !== OPERATIONS_ERRORS.spendingChangeCooldown) return null;
  const at = error.properties.changeableAt;
  return typeof at === "string" ? at : null;
}

/** "+28 from services", "−14 from services"; null when the services part is not known or 0. */
export function servicesPartText(points: number | null | undefined): string | null {
  if (points === null || points === undefined || points === 0) return null;
  return `${points > 0 ? "+" : "−"}${Math.abs(points)} from services`;
}

/** "+20 from training"; null when the training part is not known or 0 (round 12, brief T-f). */
export function trainingPartText(points: number | null | undefined): string | null {
  if (points === null || points === undefined || points === 0) return null;
  return `+${points} from training`;
}
