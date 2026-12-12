import { describe, expect, it } from "vitest";
import { z } from "zod";
import { aircraft, model } from "../testing/fixtures";
import { AircraftModelSchema, AircraftSchema, BuyAircraftAcceptedSchema, CheckAcceptedSchema } from "./fleetApi";

/** One valid and one invalid sample per response schema of the fleet api module. */
const cases: Array<[name: string, schema: z.ZodType, valid: unknown, invalid: unknown]> = [
  ["AircraftModel", AircraftModelSchema, model({ fits: true, maxWeeklyRotations: 7 }), { ...model(), fits: "yes" }],
  [
    "Aircraft",
    AircraftSchema,
    aircraft({ status: "PENDING_PAYMENT", deliveredAt: null, pendingCheck: "D", assignment: { routeId: "r-1", weeklyRotations: 5 } }),
    { ...aircraft(), pendingCheck: "B" }
  ],
  ["BuyAircraftAccepted", BuyAircraftAcceptedSchema, { aircraftId: "a-1", status: "PENDING_PAYMENT", price: 40_000_000 }, { aircraftId: "a-1", status: "ORDERED", price: 1 }],
  ["CheckAccepted", CheckAcceptedSchema, { aircraftId: "a-1", check: "A", cost: 150_000 }, { aircraftId: "a-1", check: "A" }]
];

describe("fleet response schemas", () => {
  it.each(cases)("%s accepts a valid sample", (_name, schema, valid) => {
    expect(schema.safeParse(valid).success).toBe(true);
  });

  it.each(cases)("%s rejects an invalid sample", (_name, schema, _valid, invalid) => {
    expect(schema.safeParse(invalid).success).toBe(false);
  });

  it("rejects an aircraft without its cabin layout or with fractional seats", () => {
    const { economy: _e, ...noEconomy } = aircraft();
    expect(AircraftSchema.safeParse(noEconomy).success).toBe(false);
    expect(AircraftSchema.safeParse(aircraft({ business: 1.5 })).success).toBe(false);
  });
});
