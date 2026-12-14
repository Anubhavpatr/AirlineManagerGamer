import { formatGameTime } from "../../home/model/gameClock";
import { Characteristic, CHARACTERISTICS } from "../../operations/api/operationsApi";
import { CHARACTERISTIC_LABELS } from "../../operations/model/characteristics";
import { faresChangeable } from "../../operations/model/fares";
import { ServiceCatalogueEntry, ServicePoints, ServiceState } from "../api/servicesApi";

/** Plain rules of the Services page (round 11, ADR 0040). The server stays the authority. */

export const SETTINGS = [-2, -1, 0, 1, 2] as const;
export type Setting = (typeof SETTINGS)[number];

/** The groups in page order (S-a: three groups of four). */
export const SERVICE_GROUPS = ["GROUND", "CABIN", "PARTNERS"] as const;

export const GROUP_LABELS: Readonly<Record<string, string>> = {
  GROUND: "Ground",
  CABIN: "Cabin",
  PARTNERS: "Partners"
};

/** Our labels (S-a). */
export const SERVICE_LABELS: Readonly<Record<string, string>> = {
  DESKS: "Desks and queues",
  LOUNGES: "Lounges",
  BAGGAGE: "Baggage handling",
  GATES: "Gate service",
  SEAT_PITCH: "Seat pitch",
  CATERING: "Catering",
  ENTERTAINMENT: "In-flight entertainment",
  CREW_RATIO: "Cabin crew ratio",
  STOPOVERS: "Stopover stays",
  RAIL_LINKS: "Rail and coach links",
  CLUB: "Frequent-flyer club",
  SAFETY_AUDITS: "Safety audits"
};

export function serviceLabel(serviceId: string): string {
  return SERVICE_LABELS[serviceId] ?? serviceId;
}

export function groupLabel(group: string): string {
  return GROUP_LABELS[group] ?? group;
}

const SETTING_NAMES: Record<Setting, string> = { [-2]: "Budget+", [-1]: "Budget", 0: "Standard", 1: "Premium", 2: "Premium+" };

/** "−2", "−1", "0", "+1", "+2" (a real minus sign). */
export function signedSetting(setting: number): string {
  return setting > 0 ? `+${setting}` : setting < 0 ? `−${-setting}` : "0";
}

/** "+1 Premium", "0 Standard", "−2 Budget+". */
export function settingLabel(setting: number): string {
  const name = SETTING_NAMES[setting as Setting];
  return name ? `${signedSetting(setting)} ${name}` : signedSetting(setting);
}

/** ±2 are locked until the matching research is done; ±1 and 0 are open to everyone (S-a). */
export function isSettingLocked(service: Pick<ServiceState, "budgetUnlocked" | "premiumUnlocked">, setting: number): boolean {
  if (setting <= -2) return !service.budgetUnlocked;
  if (setting >= 2) return !service.premiumUnlocked;
  return false;
}

/** A setting's effect against neutral: characteristic points and cash per passenger. */
export interface SettingEffect {
  points: Partial<Record<Characteristic, number>>;
  costPerPassenger: number;
}

/**
 * The preview of one setting, from the catalogue (S-a): `M += s × mainPerStep`,
 * `W −= s × counterPerStep`, cost `s × costPerStep` (negative = saving). Zeros are left out of
 * `points`; at 0 nothing changes.
 */
export function settingEffect(entry: ServiceCatalogueEntry, setting: number): SettingEffect {
  const points: Partial<Record<Characteristic, number>> = {};
  const add = (c: Characteristic, n: number) => {
    const total = (points[c] ?? 0) + n;
    if (total === 0) delete points[c];
    else points[c] = total;
  };
  if (setting !== 0) {
    add(entry.mainCharacteristic, setting * entry.mainPerStep);
    add(entry.counterCharacteristic, -setting * entry.counterPerStep);
  }
  return { points, costPerPassenger: setting * entry.costPerStep };
}

/** "+28", "−14", "0" (a real minus sign). */
export function signedPoints(value: number): string {
  return value > 0 ? `+${value}` : value < 0 ? `−${-value}` : "0";
}

/** "+2 cash per passenger", "−1 cash per passenger" (a saving), "no extra cost". */
export function costPerPassengerText(cost: number): string {
  if (cost === 0) return "no extra cost";
  return `${signedPoints(cost)} cash per passenger`;
}

/** "Comfort +28, Value for money −14, +4 cash per passenger"; "No change" at 0. */
export function effectText(effect: SettingEffect): string {
  const parts = CHARACTERISTICS.filter((c) => effect.points[c] !== undefined).map((c) => `${CHARACTERISTIC_LABELS[c]} ${signedPoints(effect.points[c]!)}`);
  if (parts.length === 0 && effect.costPerPassenger === 0) return "No change";
  if (effect.costPerPassenger !== 0) parts.push(costPerPassengerText(effect.costPerPassenger));
  return parts.join(", ");
}

/** A change waits for the next game day. */
export function isPending(service: Pick<ServiceState, "nextSetting">): boolean {
  return service.nextSetting !== null;
}

/** What the player chooses from: the pending setting if any, else today's. */
export function currentChoice(service: Pick<ServiceState, "setting" | "nextSetting">): number {
  return service.nextSetting ?? service.setting;
}

/** Whether the service may change at game time `gameNow` (no lock or no clock: yes; the 409 decides). */
export function isChangeable(changeableAt: string | null, gameNow: Date | null): boolean {
  return faresChangeable(changeableAt, gameNow);
}

function gameTimeText(instant: string): string {
  const at = new Date(instant);
  return Number.isNaN(at.getTime()) ? instant : formatGameTime(at);
}

/** "Next change possible at 00:00 AM Tue 13/12/2066 (game time)." */
export function cooldownText(changeableAt: string): string {
  return `Next change possible at ${gameTimeText(changeableAt)} (game time).`;
}

/** "From 13/12/2066: +1 Premium." (a date) or the game time of an instant. */
export function pendingText(service: Pick<ServiceState, "nextSetting" | "effectiveFrom">): string | null {
  if (service.nextSetting === null) return null;
  const when = service.effectiveFrom === null ? "the next game day" : /^\d{4}-\d{2}-\d{2}$/.test(service.effectiveFrom) ? dateText(service.effectiveFrom) : gameTimeText(service.effectiveFrom);
  return `From ${when}: ${settingLabel(service.nextSetting)}.`;
}

/** "2066-12-13" → "13/12/2066". */
function dateText(isoDate: string): string {
  const [y, m, d] = isoDate.split("-");
  return `${d}/${m}/${y}`;
}

export interface ServiceGroup {
  group: string;
  services: ServiceState[];
}

/** The services by group, groups in page order (unknown groups after them), services in the server's order. */
export function servicesByGroup(services: readonly ServiceState[]): ServiceGroup[] {
  const order = [...SERVICE_GROUPS, ...services.map((s) => s.group).filter((g) => !(SERVICE_GROUPS as readonly string[]).includes(g))];
  const unique = [...new Set(order)];
  return unique.map((group) => ({ group, services: services.filter((s) => s.group === group) })).filter((g) => g.services.length > 0);
}

/** Characteristics with a non-zero total from services, in the usual order. */
export function nonZeroPoints(points: ServicePoints): Array<{ characteristic: Characteristic; points: number }> {
  return CHARACTERISTICS.filter((c) => points[c] !== 0).map((c) => ({ characteristic: c, points: points[c] }));
}
