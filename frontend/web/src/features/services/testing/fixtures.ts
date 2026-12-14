import { ServiceCatalogueEntry, Services, ServiceState } from "../api/servicesApi";

/** Test data for the services tests only: the frozen catalogue of the brief (S-a). */
const ROWS: Array<[string, string, ServiceCatalogueEntry["mainCharacteristic"], number, number, number]> = [
  ["DESKS", "GROUND", "RELIABILITY", 12, 6, 1],
  ["LOUNGES", "GROUND", "COMFORT", 14, 7, 2],
  ["BAGGAGE", "GROUND", "RELIABILITY", 10, 5, 1],
  ["GATES", "GROUND", "ONBOARD_EXPERIENCE", 8, 4, 1],
  ["SEAT_PITCH", "CABIN", "COMFORT", 16, 8, 2],
  ["CATERING", "CABIN", "ONBOARD_EXPERIENCE", 14, 7, 2],
  ["ENTERTAINMENT", "CABIN", "ONBOARD_EXPERIENCE", 12, 6, 1],
  ["CREW_RATIO", "CABIN", "SAFETY", 10, 5, 2],
  ["STOPOVERS", "PARTNERS", "EXTRAS", 14, 6, 1],
  ["RAIL_LINKS", "PARTNERS", "EXTRAS", 10, 4, 1],
  ["CLUB", "PARTNERS", "EXTRAS", 12, 5, 1],
  ["SAFETY_AUDITS", "PARTNERS", "SAFETY", 14, 5, 1]
];

export const catalogue = (): ServiceCatalogueEntry[] =>
  ROWS.map(([serviceId, group, mainCharacteristic, mainPerStep, counterPerStep, costPerStep]) => ({
    serviceId,
    group,
    mainCharacteristic,
    mainPerStep,
    counterCharacteristic: "VALUE_FOR_MONEY",
    counterPerStep,
    costPerStep
  }));

export function serviceState(serviceId: string, overrides: Partial<ServiceState> = {}): ServiceState {
  const group = ROWS.find((r) => r[0] === serviceId)?.[1] ?? "GROUND";
  return { serviceId, group, setting: 0, nextSetting: null, effectiveFrom: null, changeableAt: null, budgetUnlocked: false, premiumUnlocked: false, ...overrides };
}

/** All twelve at 0, with per-service overrides. */
export function services(overrides: Record<string, Partial<ServiceState>> = {}, rest: Partial<Omit<Services, "services">> = {}): Services {
  return {
    gameDay: "2066-12-12",
    services: ROWS.map(([id]) => serviceState(id, overrides[id])),
    points: { VALUE_FOR_MONEY: 0, COMFORT: 0, RELIABILITY: 0, ONBOARD_EXPERIENCE: 0, EXTRAS: 0, SAFETY: 0 },
    costPerPassenger: 0,
    ...rest
  };
}
