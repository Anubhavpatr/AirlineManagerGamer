import { formatAmount } from "../../../shared/lib/format";
import { fareBounds } from "../../operations/model/fares";
import { signedPoints } from "../../services/model/rules";
import { CargoCharacteristic, CargoService } from "../api/cargoApi";

/** Plain rules of the Cargo page (round 13 brief C-b and C-c, ADR 0046). The server stays the authority. */

export const CARGO_CHARACTERISTIC_LABELS: Readonly<Record<CargoCharacteristic, string>> = { TRANSIT: "Transit", COVERAGE: "Coverage" };

export const CARGO_CHARACTERISTIC_HINTS: Readonly<Record<CargoCharacteristic, string>> = {
  TRANSIT: "How fast goods arrive: moves the revenue of every tonne.",
  COVERAGE: "How well your offer fits shippers: moves the demand you capture."
};

const GROUP_LABELS: Readonly<Record<string, string>> = { HANDLING: "Handling", COMMERCIAL: "Commercial" };

const SERVICE_LABELS: Readonly<Record<string, string>> = {
  PRIORITY_RAMP: "Priority ramp",
  COLD_CHAIN: "Cold chain",
  BONDED_WAREHOUSE: "Bonded warehouse",
  BROKER_NETWORK: "Broker network",
  RATE_DESK: "Rate desk",
  NIGHT_FREIGHTER_SLOTS: "Night freighter slots"
};

export function cargoServiceLabel(serviceId: string): string {
  return SERVICE_LABELS[serviceId] ?? serviceId;
}

export function cargoGroupLabel(group: string): string {
  return GROUP_LABELS[group] ?? group;
}

/** The services by group, both in the server's (catalogue) order. */
export function cargoServicesByGroup(services: readonly CargoService[]): Array<{ group: string; services: CargoService[] }> {
  return [...new Set(services.map((s) => s.group))].map((group) => ({ group, services: services.filter((s) => s.group === group) }));
}

/** The demand band of a distance (C-b): tonnes per point of market size, with its range in words. */
export function demandBand(distanceKm: number): { tonnesPerPoint: number; label: string } {
  if (distanceKm < 1_000) return { tonnesPerPoint: 3, label: "Under 1,000 km" };
  if (distanceKm < 4_000) return { tonnesPerPoint: 5, label: "1,000 to 3,999 km" };
  return { tonnesPerPoint: 7, label: "4,000 km and more" };
}

/** Why `text` is not an allowed rate (whole CASH in `ceil(ref / 2) .. 2 × ref`), or null. */
export function rateError(text: string, referenceRate: number): string | null {
  const { min, max } = fareBounds(referenceRate);
  if (text.trim() === "") return "Enter a rate.";
  const rate = Number(text);
  if (!Number.isInteger(rate)) return "Enter a whole amount.";
  if (rate < min || rate > max) return `Between ${formatAmount(min)} and ${formatAmount(max)}.`;
  return null;
}

const clamp = (n: number, min: number, max: number) => Math.min(max, Math.max(min, n));

/** A characteristic's multiplier in basis points: 9,000 at 0, 10,000 at 500, 11,000 at 1,000. */
const characteristicBp = (value: number) => 10_000 + 2 * (value - 500);

export interface CargoPreviewInput {
  demandPerDay: number;
  referenceRate: number;
  rate: number;
  capacityPerDay: number;
  characteristics: Readonly<Record<CargoCharacteristic, number>>;
}

export interface CargoPreview {
  /** Tonnes shippers offer per direction at the rate. */
  demandAtRate: number;
  /** Tonnes per direction after `COVERAGE`. */
  demandCaptured: number;
  /** Tonnes carried in both directions. */
  tonnes: number;
  /** Revenue of the day after `TRANSIT`, before costs. */
  revenue: number;
}

/** One route and day at a rate: the server's formulas (C-b), rounded where it rounds. */
export function cargoPreview({ demandPerDay, referenceRate, rate, capacityPerDay, characteristics }: CargoPreviewInput): CargoPreview {
  const rateFactorBp = clamp(20_000 - Math.floor((10_000 * rate) / referenceRate), 0, 15_000);
  const demandAtRate = Math.floor((demandPerDay * rateFactorBp) / 10_000);
  const demandCaptured = Math.floor((demandAtRate * characteristicBp(characteristics.COVERAGE)) / 10_000);
  const tonnes = 2 * Math.min(demandCaptured, capacityPerDay);
  const revenue = Math.floor((tonnes * rate * characteristicBp(characteristics.TRANSIT)) / 10_000);
  return { demandAtRate, demandCaptured, tonnes, revenue };
}

/** What limits the route at this rate, in words. */
export function previewLimitText(preview: CargoPreview, capacityPerDay: number): string {
  if (capacityPerDay === 0) return "No freighter flies this route today, so nothing is carried.";
  if (preview.demandCaptured === 0) return "No shipper pays this rate.";
  return preview.demandCaptured > capacityPerDay ? "Your freighters are full: some of this demand stays behind." : "Your freighters have room for all of this demand.";
}

/** Basis points as a percentage without needless zeros: 100 → "1 %", 150 → "1.5 %". */
export function bpText(bp: number): string {
  return `${bp / 100} %`;
}

/** "+0.6 %", "−10 %", "0 %": what a characteristic adds (at most ±10 %). */
export function characteristicEffectText(value: number): string {
  const bp = characteristicBp(value) - 10_000;
  return `${bp > 0 ? "+" : bp < 0 ? "−" : ""}${bpText(Math.abs(bp))}`;
}

/** The warning about passengers lost to specialised cargo services, or null at 0. */
export function penaltyText(penaltyBp: number): string | null {
  return penaltyBp > 0 ? `Your specialised cargo services lower the passenger demand of all your routes by ${bpText(penaltyBp)}.` : null;
}

/** CASH per tonne carried (C-b): the sum of today's settings, never below 0. */
export function serviceCostPerTonne(services: ReadonlyArray<Pick<CargoService, "setting">>): number {
  return Math.max(
    0,
    services.reduce((sum, s) => sum + s.setting, 0)
  );
}

/** One setting against neutral: "Coverage +40, +1 cash per tonne, passenger demand −1 %"; "No change" at 0. */
export function cargoSettingText(service: Pick<CargoService, "characteristic" | "pointsPerStep" | "passengerDemandPerStepBp">, setting: number): string {
  if (setting === 0) return "No change";
  const parts = [`${CARGO_CHARACTERISTIC_LABELS[service.characteristic]} ${signedPoints(setting * service.pointsPerStep)}`, `${signedPoints(setting)} cash per tonne`];
  const penalty = Math.max(0, setting) * service.passengerDemandPerStepBp;
  if (penalty > 0) parts.push(`passenger demand −${bpText(penalty)}`);
  return parts.join(", ");
}
