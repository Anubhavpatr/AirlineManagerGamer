import { CargoDay, CargoOverview, CargoRoute, CargoService, CargoServices } from "../api/cargoApi";

/** Test data for the cargo tests only. DXB-LHR: sizes 10 + 10, 5,492 km, band 7, one AF-60 flying once a day. */
export function cargoRoute(overrides: Partial<CargoRoute> = {}): CargoRoute {
  return {
    routeId: "r-1",
    from: "DXB",
    to: "LHR",
    distanceKm: 5_492,
    demandPerDay: 140,
    referenceRate: 609,
    rate: 609,
    nextRate: null,
    rateChangeableAt: null,
    capacityPerDay: 60,
    freighters: 1,
    ...overrides
  };
}

export function cargo(overrides: Partial<CargoOverview> = {}): CargoOverview {
  return {
    unlocked: true,
    gameDay: "2066-12-12",
    characteristics: { TRANSIT: 500, COVERAGE: 500 },
    passengerDemandPenaltyBp: 0,
    routes: [cargoRoute()],
    ...overrides
  };
}

/** The frozen catalogue of the brief (C-c). */
const ROWS: Array<[string, string, CargoService["characteristic"], number, number]> = [
  ["PRIORITY_RAMP", "HANDLING", "TRANSIT", 30, 0],
  ["COLD_CHAIN", "HANDLING", "COVERAGE", 25, 0],
  ["BONDED_WAREHOUSE", "HANDLING", "COVERAGE", 40, 100],
  ["BROKER_NETWORK", "COMMERCIAL", "COVERAGE", 30, 0],
  ["RATE_DESK", "COMMERCIAL", "TRANSIT", 25, 0],
  ["NIGHT_FREIGHTER_SLOTS", "COMMERCIAL", "TRANSIT", 40, 100]
];

/** All six at 0, with per-service overrides. */
export function cargoServices(overrides: Record<string, Partial<CargoService>> = {}, rest: Partial<Omit<CargoServices, "services">> = {}): CargoServices {
  return {
    services: ROWS.map(([serviceId, group, characteristic, pointsPerStep, passengerDemandPerStepBp]) => ({
      serviceId,
      group,
      characteristic,
      pointsPerStep,
      setting: 0,
      nextSetting: null,
      effectiveFrom: null,
      changeableAt: null,
      budgetUnlocked: false,
      premiumUnlocked: false,
      passengerDemandPerStepBp,
      ...overrides[serviceId]
    })),
    points: { TRANSIT: 0, COVERAGE: 0 },
    passengerDemandPenaltyBp: 0,
    ...rest
  };
}

export function cargoDay(overrides: Partial<CargoDay> = {}): CargoDay {
  return { gameDay: "2066-12-11", status: "SETTLED", tonnes: 120, revenue: 73_080, flightCosts: 16_776, serviceCost: 120, net: 56_184, ...overrides };
}
