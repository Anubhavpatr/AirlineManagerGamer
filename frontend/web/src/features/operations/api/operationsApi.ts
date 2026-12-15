import { z } from "zod";
import { httpGet, httpPost, httpPut } from "../../../shared/api/httpClient";

/**
 * Mirrors operations-service's HTTP API (docs/next/round-7-brief.md, section B "HTTP API"; frozen
 * for round 7). Versioned with the backend: change both together. The player is taken from the JWT
 * only. Every response is parsed with the schema next to it; the types are inferred from the schemas.
 * The per-class shape `{ economy, business, first }` is decision 1 of docs/decisions/agent-opsui.md.
 */

export const SEAT_CLASSES = ["economy", "business", "first"] as const;
export type SeatClass = (typeof SEAT_CLASSES)[number];

const wholeAmount = z.number().int();
const nonNegative = z.number().min(0);

/** Fares in whole CASH units per class (one leg). */
export const FaresSchema = z.object({ economy: wholeAmount.positive(), business: wholeAmount.positive(), first: wholeAmount.positive() });
export type Fares = z.infer<typeof FaresSchema>;

/** A non-negative figure per class (passengers or seats per day). */
const PerClassAmountSchema = z.object({ economy: nonNegative, business: nonNegative, first: nonNegative });
export type PerClassAmount = z.infer<typeof PerClassAmountSchema>;

const fraction = z.number().min(0).max(1);
/** Load factor per class, a fraction 0..1. */
const PerClassFractionSchema = z.object({ economy: fraction, business: fraction, first: fraction });

/** One open route's market as the player sees it: fares, demand against offer, estimated profit. */
export const RouteMarketSchema = z.object({
  routeId: z.string(),
  /** IATA code of the origin airport. */
  from: z.string(),
  /** IATA code of the destination airport. */
  to: z.string(),
  fares: FaresSchema,
  /** The fares where revenue peaks; the allowed range is ref / 2 .. 2 × ref. */
  referenceFares: FaresSchema,
  /** Passengers per day each way at the current fares. */
  demandPerDay: PerClassAmountSchema,
  /** Seats per day each way from the weekly calendars of the route's aircraft. */
  offeredSeatsPerDay: PerClassAmountSchema,
  loadFactor: PerClassFractionSchema,
  /** Whole CASH, negative for a loss. */
  estimatedDailyProfit: wholeAmount,
  /** ISO game instant from which the fares may change again; null when they may change now. */
  faresChangeableAt: z.string().nullable()
});
export type RouteMarket = z.infer<typeof RouteMarketSchema>;

export const RouteMarketListSchema = z.array(RouteMarketSchema);

/** One aircraft flying the route. */
export const RouteAircraftSchema = z.object({
  aircraftId: z.string(),
  departuresPerWeek: z.number().int().min(0),
  estimatedDailyProfit: wholeAmount
});
export type RouteAircraft = z.infer<typeof RouteAircraftSchema>;

/** `GET /routes/{routeId}`: the market plus the aircraft on it. */
export const RouteMarketDetailSchema = RouteMarketSchema.extend({ aircraft: z.array(RouteAircraftSchema) });
export type RouteMarketDetail = z.infer<typeof RouteMarketDetailSchema>;

export const StudyKindSchema = z.enum(["AUDIT", "SIMULATION"]);
export type StudyKind = z.infer<typeof StudyKindSchema>;

/** PENDING_PAYMENT → COMPLETED | CANCELLED (the round 4 audit saga). */
export const StudyStatusSchema = z.enum(["PENDING_PAYMENT", "COMPLETED", "CANCELLED"]);
export type StudyStatus = z.infer<typeof StudyStatusSchema>;

/**
 * Additive (round 8, brief section C.2): the fee before the research discount and the discount
 * applied, in percent. `cost` stays what is charged. Missing or null means no discount is known.
 */
const DiscountFields = {
  baseCost: wholeAmount.min(0).nullable().optional(),
  discountPercent: z.number().min(0).max(100).nullable().optional()
};

/** The 202 of a simulation or an audit: the fee is requested from the wallet. */
export const StudyAcceptedSchema = z.object({ studyId: z.string(), status: StudyStatusSchema, cost: wholeAmount.min(0), ...DiscountFields });
export type StudyAccepted = z.infer<typeof StudyAcceptedSchema>;

/** What a study found for one class (decision 2): the fare where revenue peaks, demand there, turnover if all is carried. */
export const StudyClassResultSchema = z.object({ idealFare: nonNegative, demand: nonNegative, turnover: nonNegative });
export type StudyClassResult = z.infer<typeof StudyClassResultSchema>;

const PerClassStudyResultSchema = z.object({ economy: StudyClassResultSchema, business: StudyClassResultSchema, first: StudyClassResultSchema });

/**
 * What operations-service sends for an audit (`StudyResponse.AuditDto`): per class the ideal fare,
 * demand each way per week and per day, and the weekly turnover (both legs, all demand carried).
 */
const AuditFiguresSchema = z.object({ idealFare: nonNegative, weeklyDemand: nonNegative, demandPerDay: nonNegative, weeklyTurnover: nonNegative });
const AuditResultWireSchema = z.object({
  distanceKm: nonNegative,
  classes: z.object({ economy: AuditFiguresSchema, business: AuditFiguresSchema, first: AuditFiguresSchema })
});

/** What operations-service sends for a simulation (`EstimateDto`): the market estimate at the simulated fares. */
const SimulationResultWireSchema = z.object({
  fares: FaresSchema,
  referenceFares: FaresSchema,
  demandPerDay: PerClassAmountSchema,
  offeredSeatsPerDay: PerClassAmountSchema,
  loadFactor: PerClassFractionSchema,
  estimatedDailyProfit: wholeAmount
});

type PerClassStudyResult = z.infer<typeof PerClassStudyResultSchema>;
const perClass = (f: (c: SeatClass) => StudyClassResult): PerClassStudyResult => ({ economy: f("economy"), business: f("business"), first: f("first") });

/**
 * A completed study's result, read as the panel shows it: per class the ideal fare, demand per day and
 * turnover per day (both legs, all demand carried). The audit and simulation shapes of the backend are
 * mapped to it; the plain per-class shape is accepted as is.
 */
export const StudyResultSchema = z.union([
  PerClassStudyResultSchema,
  AuditResultWireSchema.transform((a) =>
    perClass((c) => ({ idealFare: a.classes[c].idealFare, demand: a.classes[c].demandPerDay, turnover: Math.floor(a.classes[c].weeklyTurnover / 7) }))
  ),
  SimulationResultWireSchema.transform((s) =>
    perClass((c) => ({ idealFare: s.referenceFares[c], demand: s.demandPerDay[c], turnover: 2 * s.fares[c] * s.demandPerDay[c] }))
  )
]);
export type StudyResult = z.infer<typeof StudyResultSchema>;

export const StudySchema = z.object({
  studyId: z.string(),
  kind: StudyKindSchema,
  status: StudyStatusSchema,
  cost: wholeAmount.min(0),
  /** ISO date of the game day the study was taken; null while it waits for payment. */
  gameDay: z.string().nullable(),
  /** Game days since it was taken (an audit grows less reliable); null while it waits for payment. */
  ageGameDays: z.number().int().min(0).nullable(),
  /** Null until COMPLETED. */
  result: StudyResultSchema.nullable(),
  /** Additive: why the study was cancelled (e.g. `wallet.insufficient_funds`). */
  cancelReason: z.string().nullable().optional(),
  ...DiscountFields
});
export type Study = z.infer<typeof StudySchema>;

/**
 * A day's settlement. The brief's table says PENDING, its aggregate PENDING_PAYMENT: both are
 * accepted and read as "pending" (decision 9).
 */
export const ResultStatusSchema = z.enum(["SETTLED", "UNPAID", "PENDING", "PENDING_PAYMENT"]);
export type ResultStatus = z.infer<typeof ResultStatusSchema>;

export const ResultLineSchema = z.object({ routeId: z.string(), passengers: z.number().int().min(0), revenue: wholeAmount, costs: wholeAmount });
export type ResultLine = z.infer<typeof ResultLineSchema>;

export const DailyResultSchema = z.object({
  /** ISO date of the game day. */
  gameDay: z.string(),
  revenue: wholeAmount,
  costs: wholeAmount,
  profit: wholeAmount,
  status: ResultStatusSchema,
  lines: z.array(ResultLineSchema),
  /** Additive (round 9, brief B1): one seventh of the weekly loan payments, accounting only. Missing / null: not known. */
  loanCharges: wholeAmount.nullable().optional(),
  /** Additive (round 9, round 10): `revenue − costs − loanCharges − payroll`. Missing / null: not known. */
  structuralProfit: wholeAmount.nullable().optional(),
  /** Additive (round 10, brief B1): the day's staff payroll, accounting only (staff pays it itself). Missing / null: not known. */
  payroll: wholeAmount.nullable().optional()
});
export type DailyResult = z.infer<typeof DailyResultSchema>;

export const DailyResultListSchema = z.array(DailyResultSchema);

/** Stable error codes of operations-service the client has words for. */
export const OPERATIONS_ERRORS = {
  fareOutOfRange: "operations.fare_out_of_range",
  fareChangeCooldown: "operations.fare_change_cooldown",
  routeMarketNotFound: "operations.route_market_not_found",
  routeClosed: "operations.route_closed",
  studyNotFound: "operations.study_not_found",
  spendingChangeCooldown: "operations.spending_change_cooldown",
  spendingOutOfRange: "operations.spending_out_of_range"
} as const;

/** The six passenger characteristics (brief B4); research points go to all but SAFETY. */
export const CHARACTERISTICS = ["VALUE_FOR_MONEY", "COMFORT", "RELIABILITY", "ONBOARD_EXPERIENCE", "EXTRAS", "SAFETY"] as const;
export type Characteristic = (typeof CHARACTERISTICS)[number];

const characteristicValue = z.number().min(0).max(1000);
const researchTotal = z.number().int().min(0);
const servicePoints = z.number().int();

/** Bonuses in force, percentages up to 2 decimals (negative for a malus); `extrasPerPassenger` in CASH. */
export const CharacteristicBonusesSchema = z.object({
  economyShortHaulPercent: z.number(),
  premiumPercent: z.number(),
  economyBusinessPercent: z.number(),
  longHaulPercent: z.number(),
  extrasPerPassenger: z.number(),
  costPercent: z.number()
});
export type CharacteristicBonuses = z.infer<typeof CharacteristicBonusesSchema>;

/**
 * `GET /operations/characteristics` (round 9, brief B5): the six values 0..1000, the allocated
 * research points behind five of them, the bonuses, and the spending level −500..+500 with the game
 * instant from which it may change again (null: now).
 */
export const CharacteristicsSchema = z.object({
  gameDay: z.string().nullable(),
  spendingLevel: z.number().int().min(-500).max(500),
  spendingChangeableAt: z.string().nullable(),
  values: z.object({
    VALUE_FOR_MONEY: characteristicValue,
    COMFORT: characteristicValue,
    RELIABILITY: characteristicValue,
    ONBOARD_EXPERIENCE: characteristicValue,
    EXTRAS: characteristicValue,
    SAFETY: characteristicValue
  }),
  researchPoints: z.object({ VALUE_FOR_MONEY: researchTotal, COMFORT: researchTotal, RELIABILITY: researchTotal, ONBOARD_EXPERIENCE: researchTotal, EXTRAS: researchTotal }),
  bonuses: CharacteristicBonusesSchema,
  /**
   * Additive (round 11, brief S-d): the points from services per characteristic, signed integers.
   * Every key optional and the block nullable and optional (decision 4 of agent-servicesui.md):
   * missing means not known, and the panel then shows no services part.
   */
  services: z
    .object({
      VALUE_FOR_MONEY: servicePoints,
      COMFORT: servicePoints,
      RELIABILITY: servicePoints,
      ONBOARD_EXPERIENCE: servicePoints,
      EXTRAS: servicePoints,
      SAFETY: servicePoints
    })
    .partial()
    .nullable()
    .optional(),
  /**
   * Additive (round 12, brief T-f): today's points from staff training per characteristic, integers
   * >= 0. Read like `services` (decision 3 of agent-trainingui.md): missing means not known.
   */
  training: z
    .object({
      VALUE_FOR_MONEY: researchTotal,
      COMFORT: researchTotal,
      RELIABILITY: researchTotal,
      ONBOARD_EXPERIENCE: researchTotal,
      EXTRAS: researchTotal,
      SAFETY: researchTotal
    })
    .partial()
    .nullable()
    .optional()
});
export type Characteristics = z.infer<typeof CharacteristicsSchema>;

/** Round 12 (brief M-c): a forecast day is the settled result (`ACTUAL`) or an estimate. */
export const ForecastKindSchema = z.enum(["ACTUAL", "ESTIMATE"]);
export type ForecastKind = z.infer<typeof ForecastKindSchema>;

/** One day of the structural forecast: `structuralProfit = turnover − flightCosts − loanCharges − payroll`. */
export const ForecastDaySchema = z.object({
  /** ISO date of the game day (as `gameDay` of the daily results). */
  gameDay: z.string(),
  kind: ForecastKindSchema,
  turnover: wholeAmount,
  flightCosts: wholeAmount,
  loanCharges: wholeAmount,
  payroll: wholeAmount,
  structuralProfit: wholeAmount
});
export type ForecastDay = z.infer<typeof ForecastDaySchema>;

/**
 * `GET /operations/forecast` (round 12, brief M-c, M-d): `today − 1`, `today`, `today + 1` and
 * `today + 8`; `days` empty while `gameDay` is null (no game day yet).
 */
export const ForecastSchema = z.object({
  gameDay: z.string().nullable(),
  days: z.array(ForecastDaySchema)
});
export type Forecast = z.infer<typeof ForecastSchema>;

export function getForecast(): Promise<Forecast> {
  return httpGet("/operations/forecast", ForecastSchema);
}

export function listRouteMarkets(): Promise<RouteMarket[]> {
  return httpGet("/operations/routes", RouteMarketListSchema);
}

export function getRouteMarket(routeId: string): Promise<RouteMarketDetail> {
  return httpGet(`/operations/routes/${encodeURIComponent(routeId)}`, RouteMarketDetailSchema);
}

/** `200`: the market with the new fares (they apply from the next game day). */
export function setFares(routeId: string, fares: Fares): Promise<RouteMarket> {
  return httpPut(`/operations/routes/${encodeURIComponent(routeId)}/fares`, fares, RouteMarketSchema);
}

/** A paid simulation of these fares (they are not applied). */
export function requestSimulation(routeId: string, fares: Fares): Promise<StudyAccepted> {
  return httpPost(`/operations/routes/${encodeURIComponent(routeId)}/simulations`, fares, StudyAcceptedSchema);
}

/** A paid audit of a pair (IATA codes). */
export function requestAudit(pair: { from: string; to: string }): Promise<StudyAccepted> {
  return httpPost("/operations/audits", pair, StudyAcceptedSchema);
}

export function getStudy(studyId: string): Promise<Study> {
  return httpGet(`/operations/studies/${encodeURIComponent(studyId)}`, StudySchema);
}

/** The last `days` game days, newest first. */
export function listResults(days: number): Promise<DailyResult[]> {
  return httpGet(`/operations/results?days=${days}`, DailyResultListSchema);
}

export function getCharacteristics(): Promise<Characteristics> {
  return httpGet("/operations/characteristics", CharacteristicsSchema);
}

/** `200` with the characteristics; the level applies from the next game day. */
export function setSpending(level: number): Promise<Characteristics> {
  return httpPut("/operations/spending", { level }, CharacteristicsSchema);
}
