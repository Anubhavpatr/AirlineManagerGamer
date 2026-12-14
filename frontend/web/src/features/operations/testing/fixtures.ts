import { Characteristics, DailyResult, Forecast, RouteMarket, RouteMarketDetail, Study } from "../api/operationsApi";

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

/** Round 9: the characteristics read model. */
export function characteristics(overrides: Partial<Characteristics> = {}): Characteristics {
  return {
    gameDay: "2066-09-11",
    spendingLevel: 0,
    spendingChangeableAt: null,
    values: { VALUE_FOR_MONEY: 640, COMFORT: 380, RELIABILITY: 500, ONBOARD_EXPERIENCE: 560, EXTRAS: 750, SAFETY: 500 },
    researchPoints: { VALUE_FOR_MONEY: 120, COMFORT: 0, RELIABILITY: 0, ONBOARD_EXPERIENCE: 60, EXTRAS: 0 },
    bonuses: { economyShortHaulPercent: 2.24, premiumPercent: -2.4, economyBusinessPercent: 0, longHaulPercent: 0.96, extrasPerPassenger: 2, costPercent: 0 },
    ...overrides
  };
}

/** Round 12: the structural forecast on game day 2066-12-15: yesterday settled, then three estimates (today + 8 last). */
export function forecast(overrides: Partial<Forecast> = {}): Forecast {
  return {
    gameDay: "2066-12-15",
    days: [
      { gameDay: "2066-12-14", kind: "ACTUAL", turnover: 26_000, flightCosts: 9_200, loanCharges: 1_815, payroll: 1_200, structuralProfit: 13_785 },
      { gameDay: "2066-12-15", kind: "ESTIMATE", turnover: 25_000, flightCosts: 9_000, loanCharges: 1_815, payroll: 1_200, structuralProfit: 12_985 },
      { gameDay: "2066-12-16", kind: "ESTIMATE", turnover: 24_000, flightCosts: 9_000, loanCharges: 1_815, payroll: 1_200, structuralProfit: 11_985 },
      { gameDay: "2066-12-23", kind: "ESTIMATE", turnover: 27_000, flightCosts: 9_500, loanCharges: 1_815, payroll: 1_200, structuralProfit: 14_485 }
    ],
    ...overrides
  };
}
