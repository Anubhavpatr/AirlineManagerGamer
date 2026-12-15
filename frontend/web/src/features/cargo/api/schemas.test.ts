import { describe, expect, it } from "vitest";
import { z } from "zod";
import { cargo, cargoDay, cargoRoute, cargoServices } from "../testing/fixtures";
import { CargoDaySchema, CargoOverviewSchema, CargoRouteSchema, CargoServicesSchema } from "./cargoApi";

/** One valid and one invalid sample per response variant of the cargo api module (brief C-e). */
const pending = { nextSetting: 1, effectiveFrom: "2066-12-13", changeableAt: "2066-12-13T00:00:00Z" };
const cases: Array<[name: string, schema: z.ZodType, valid: unknown, invalid: unknown]> = [
  ["overview: unlocked", CargoOverviewSchema, cargo(), { ...cargo(), unlocked: null }],
  ["overview: locked, no game day, no route", CargoOverviewSchema, cargo({ unlocked: false, gameDay: null, routes: [] }), { ...cargo(), routes: null }],
  ["overview: a penalty", CargoOverviewSchema, cargo({ passengerDemandPenaltyBp: 400 }), cargo({ passengerDemandPenaltyBp: -100 })],
  ["overview: characteristic edges", CargoOverviewSchema, cargo({ characteristics: { TRANSIT: 0, COVERAGE: 1000 } }), cargo({ characteristics: { TRANSIT: 0, COVERAGE: 1001 } })],
  ["route: rate changed today", CargoRouteSchema, cargoRoute({ nextRate: 700, rateChangeableAt: "2066-12-13T00:00:00Z" }), cargoRoute({ nextRate: 700.5 })],
  ["route: a zero reference rate is refused", CargoRouteSchema, cargoRoute({ referenceRate: 60 }), cargoRoute({ referenceRate: 0 })],
  ["services: neutral", CargoServicesSchema, cargoServices(), cargoServices({ COLD_CHAIN: { setting: 3 } })],
  ["services: pending, negative points", CargoServicesSchema, cargoServices({ COLD_CHAIN: pending }, { points: { TRANSIT: -30, COVERAGE: 25 } }), cargoServices({}, { points: { TRANSIT: 0.5, COVERAGE: 0 } })],
  ["day: settled", CargoDaySchema, cargoDay(), { ...cargoDay(), status: "PAID" }],
  ["day: unpaid loss", CargoDaySchema, cargoDay({ status: "UNPAID", net: -500 }), cargoDay({ tonnes: -1 })],
  ["day: pending", CargoDaySchema, cargoDay({ status: "PENDING" }), { ...cargoDay(), net: null }]
];

describe("cargo response schemas", () => {
  it.each(cases)("%s: accepts a valid sample", (_name, schema, valid) => {
    expect(schema.safeParse(valid).success).toBe(true);
  });

  it.each(cases)("%s: rejects an invalid sample", (_name, schema, _valid, invalid) => {
    expect(schema.safeParse(invalid).success).toBe(false);
  });

  it("accepts an unknown service and group, but not a third characteristic", () => {
    expect(CargoServicesSchema.safeParse(cargoServices({ COLD_CHAIN: { serviceId: "DRONES", group: "NEW" } })).success).toBe(true);
    const body = cargoServices();
    expect(CargoServicesSchema.safeParse({ ...body, services: [{ ...body.services[0], characteristic: "SPEED" }] }).success).toBe(false);
  });
});
