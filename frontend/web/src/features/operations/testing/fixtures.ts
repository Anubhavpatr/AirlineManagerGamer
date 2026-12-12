import { DailyResult, RouteMarket, RouteMarketDetail, Study } from "../api/operationsApi";

/** Test data for the operations tests only. */
export function market(overrides: Partial<RouteMarket> = {}): RouteMarket {
  return {
    routeId: "r-1",
    from: "DXB",
    to: "LHR",
    fares: { economy: 540, business: 1404, first: 2430 },
    referenceFares: { economy: 540, business: 1404, first: 2430 },
    demandPerDay: { economy: 300, business: 36, first: 9 },
    offeredSeatsPerDay: { economy: 400, business: 34, first: 4 },
    loadFactor: { economy: 0.75, business: 1, first: 1 },
    estimatedDailyProfit: 125_000,
    faresChangeableAt: null,
    ...overrides
  };
}

export function marketDetail(overrides: Partial<RouteMarketDetail> = {}): RouteMarketDetail {
  return { ...market(), aircraft: [{ aircraftId: "a-1", departuresPerWeek: 7, estimatedDailyProfit: 125_000 }], ...overrides };
}

export function study(overrides: Partial<Study> = {}): Study {
  return {
    studyId: "s-1",
    kind: "SIMULATION",
    status: "COMPLETED",
    cost: 5_000,
    gameDay: "2066-09-12",
    ageGameDays: 0,
    result: {
      economy: { idealFare: 540, demand: 300, turnover: 324_000 },
      business: { idealFare: 1404, demand: 36, turnover: 101_088 },
      first: { idealFare: 2430, demand: 9, turnover: 43_740 }
    },
    ...overrides
  };
}

export function dailyResult(overrides: Partial<DailyResult> = {}): DailyResult {
  return {
    gameDay: "2066-09-11",
    revenue: 500_000,
    costs: 375_000,
    profit: 125_000,
    status: "SETTLED",
    lines: [{ routeId: "r-1", passengers: 680, revenue: 500_000, costs: 375_000 }],
    ...overrides
  };
}
