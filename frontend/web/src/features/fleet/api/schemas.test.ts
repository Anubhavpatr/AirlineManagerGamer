import { describe, expect, it } from "vitest";
import { z } from "zod";
import { aircraft, model } from "../testing/fixtures";
import { AircraftModelSchema, AircraftSchema, BuyAircraftAcceptedSchema, CheckAcceptedSchema, SaleAcceptedSchema, SaleQuoteSchema } from "./fleetApi";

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
  ["CheckAccepted", CheckAcceptedSchema, { aircraftId: "a-1", check: "A", cost: 150_000 }, { aircraftId: "a-1", check: "A" }],
  [
    "Aircraft (round 6: in delivery)",
    AircraftSchema,
    aircraft({ status: "IN_DELIVERY", deliveredAt: null, deliveryDueAt: "2026-12-12T10:30:00Z" }),
    { ...aircraft(), status: "DELIVERING" }
  ],
  [
    "Aircraft (round 6: schedule)",
    AircraftSchema,
    aircraft({ assignment: { routeId: "r-1", weeklyRotations: 2 }, departures: [0, 10_000], roundTripMinutes: 540, utilisation: 0.107 }),
    { ...aircraft(), departures: [10_080] }
  ],
  ["SaleQuote", SaleQuoteSchema, { value: 25_000_000, partsValue: 4_000_000, ageBand: 2, wear: 10.5 }, { value: 25_000_000, partsValue: 4_000_000, ageBand: 2.5, wear: 10 }],
  ["SaleAccepted", SaleAcceptedSchema, { aircraftId: "a-1", value: 25_000_000, requestId: "req-1" }, { aircraftId: "a-1", value: "25000000", requestId: "req-1" }]
];

describe("fleet response schemas", () => {
  it.each(cases)("%s accepts a valid sample", (_name, schema, valid) => {
    expect(schema.safeParse(valid).success).toBe(true);
  });

  it.each(cases)("%s rejects an invalid sample", (_name, schema, _valid, invalid) => {
    expect(schema.safeParse(invalid).success).toBe(false);
  });

  it("accepts an aircraft from a backend without the round 6 fields, and rejects a bad round trip", () => {
    const { deliveryDueAt: _d, departures: _p, roundTripMinutes: _r, utilisation: _u, ...round5 } = aircraft({ deliveryDueAt: null });
    expect(AircraftSchema.safeParse(round5).success).toBe(true);
    expect(AircraftSchema.safeParse(aircraft({ roundTripMinutes: 0 })).success).toBe(false);
    expect(AircraftSchema.safeParse(aircraft({ departures: [1.5] })).success).toBe(false);
  });

  it("rejects an aircraft without its cabin layout or with fractional seats", () => {
    const { economy: _e, ...noEconomy } = aircraft();
    expect(AircraftSchema.safeParse(noEconomy).success).toBe(false);
    expect(AircraftSchema.safeParse(aircraft({ business: 1.5 })).success).toBe(false);
  });
});
