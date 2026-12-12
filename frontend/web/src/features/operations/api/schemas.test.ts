import { describe, expect, it } from "vitest";
import { z } from "zod";
import { HomeDashboardV1Schema, HomeOperationsSchema } from "../../home/api/homeApi";
import { dailyResult, market, marketDetail, study } from "../testing/fixtures";
import { DailyResultListSchema, RouteMarketDetailSchema, RouteMarketListSchema, RouteMarketSchema, StudyAcceptedSchema, StudySchema } from "./operationsApi";

/** One valid and one invalid sample per response schema of the operations api module (and Home's new block). */
const cases: Array<[name: string, schema: z.ZodType, valid: unknown, invalid: unknown]> = [
  ["RouteMarket list", RouteMarketListSchema, [market(), market({ routeId: "r-2", faresChangeableAt: "2066-09-13T00:00:00Z", estimatedDailyProfit: -4_000 })], [{ ...market(), loadFactor: { economy: 1.2, business: 0, first: 0 } }]],
  ["RouteMarket (fares PUT)", RouteMarketSchema, market(), { ...market(), fares: { economy: 540.5, business: 1404, first: 2430 } }],
  ["RouteMarketDetail", RouteMarketDetailSchema, marketDetail(), { ...marketDetail(), aircraft: [{ aircraftId: "a-1", departuresPerWeek: -1, estimatedDailyProfit: 0 }] }],
  ["StudyAccepted", StudyAcceptedSchema, { studyId: "s-1", status: "PENDING_PAYMENT", cost: 5_000 }, { studyId: "s-1", status: "REQUESTED", cost: 5_000 }],
  ["Study (completed)", StudySchema, study(), { ...study(), kind: "SURVEY" }],
  ["Study (pending)", StudySchema, study({ status: "PENDING_PAYMENT", result: null, gameDay: null, ageGameDays: null }), { ...study(), ageGameDays: -1 }],
  ["DailyResult list", DailyResultListSchema, [dailyResult(), dailyResult({ gameDay: "2066-09-10", status: "UNPAID", profit: -3_000, lines: [] })], [{ ...dailyResult(), status: "PAID" }]],
  ["Home operations", HomeOperationsSchema, { gameDay: "2066-09-11", revenue: 500_000, costs: 375_000, profit: 125_000, unpaid: false }, { gameDay: "2066-09-11", revenue: 500_000, costs: 375_000, profit: 125_000 }]
];

describe("operations response schemas", () => {
  it.each(cases)("%s accepts a valid sample", (_name, schema, valid) => {
    expect(schema.safeParse(valid).success).toBe(true);
  });

  it.each(cases)("%s rejects an invalid sample", (_name, schema, _valid, invalid) => {
    expect(schema.safeParse(invalid).success).toBe(false);
  });

  it("rejects a market without its per-class demand", () => {
    const { demandPerDay: _d, ...noDemand } = market();
    expect(RouteMarketSchema.safeParse(noDemand).success).toBe(false);
  });

  it("accepts a study without the optional cancel reason, and one with it", () => {
    expect(StudySchema.safeParse(study({ status: "CANCELLED", result: null, cancelReason: "wallet.insufficient_funds" })).success).toBe(true);
  });

  it("maps the audit result operations-service sends to the per-class view", () => {
    const figures = (idealFare: number, demandPerDay: number) => ({ idealFare, weeklyDemand: demandPerDay * 7, demandPerDay, weeklyTurnover: 2 * demandPerDay * 7 * idealFare });
    const audit = { distanceKm: 5_497, classes: { economy: figures(535, 300), business: figures(1391, 36), first: figures(2408, 9) } };
    const parsed = StudySchema.parse({ ...study({ kind: "AUDIT" }), result: audit });
    expect(parsed.result?.economy).toEqual({ idealFare: 535, demand: 300, turnover: 2 * 300 * 535 });
    expect(parsed.result?.first).toEqual({ idealFare: 2408, demand: 9, turnover: 2 * 9 * 2408 });
  });

  it("maps the simulation result operations-service sends to the per-class view", () => {
    const m = market({ fares: { economy: 600, business: 1404, first: 2430 } });
    const simulation = { fares: m.fares, referenceFares: m.referenceFares, demandPerDay: m.demandPerDay, offeredSeatsPerDay: m.offeredSeatsPerDay, loadFactor: m.loadFactor, estimatedDailyProfit: -1_000, aircraft: [] };
    const parsed = StudySchema.parse({ ...study(), result: simulation });
    expect(parsed.result?.economy).toEqual({ idealFare: 540, demand: 300, turnover: 2 * 600 * 300 });
    expect(StudySchema.safeParse({ ...study(), result: { ...simulation, loadFactor: { economy: 2, business: 0, first: 0 } } }).success).toBe(false);
  });

  it("accepts an unpaid flag or an unpaid amount in Home's block", () => {
    const base = { gameDay: "2066-09-11", revenue: 0, costs: 3_000, profit: -3_000 };
    expect(HomeOperationsSchema.safeParse({ ...base, unpaid: true }).success).toBe(true);
    expect(HomeOperationsSchema.safeParse({ ...base, unpaid: 3_000 }).success).toBe(true);
    expect(HomeOperationsSchema.safeParse({ ...base, unpaid: -1 }).success).toBe(false);
  });

  it("parses a Home dashboard with, without and with a null operations block", () => {
    const home = { player: null, airline: null, wallet: null, gameTime: null, routes: [], badges: { tasks: 0, research: 0, lottery: 0, stock: 0 } };
    expect(HomeDashboardV1Schema.safeParse(home).success).toBe(true);
    expect(HomeDashboardV1Schema.safeParse({ ...home, operations: null }).success).toBe(true);
    expect(HomeDashboardV1Schema.safeParse({ ...home, operations: { gameDay: "2066-09-11", revenue: 1, costs: 0, profit: 1, unpaid: false } }).success).toBe(true);
    expect(HomeDashboardV1Schema.safeParse({ ...home, operations: { gameDay: "2066-09-11" } }).success).toBe(false);
  });
});
