import { describe, expect, it } from "vitest";
import { z } from "zod";
import { audit, auditResult, CONTINENTS, DXB, EU_COUNTRIES, hub, hubQuote, routeQuote, routeView } from "../testing/fixtures";
import {
  AuditAcceptedSchema,
  AuditSchema,
  HubAcceptedSchema,
  HubQuoteSchema,
  HubSchema,
  OpenRouteAcceptedSchema,
  RouteQuoteSchema,
  RouteViewSchema
} from "./networkApi";
import { AirportSchema, ContinentSchema, CountrySchema, MarketAirportSchema } from "./worldApi";

/** One valid and one invalid sample per response schema of the network and world api modules. */
const cases: Array<[name: string, schema: z.ZodType, valid: unknown, invalid: unknown]> = [
  ["RouteView", RouteViewSchema, routeView({ status: "PENDING_PAYMENT", openedAt: null, distanceKm: null }), { ...routeView(), status: "OPEN" }],
  ["OpenRouteAccepted", OpenRouteAcceptedSchema, { routeId: "r-1", status: "PENDING_PAYMENT", cost: 1_000 }, { routeId: "r-1", status: "PENDING_PAYMENT" }],
  ["RouteQuote", RouteQuoteSchema, routeQuote("LHR"), { ...routeQuote("LHR"), price: "179760" }],
  ["Hub", HubSchema, hub({ status: "CANCELLED", cancelReason: "wallet.insufficient_funds", activeAt: null }), { ...hub(), free: "yes" }],
  ["HubQuote", HubQuoteSchema, hubQuote("LHR", 890_000), { iata: "LHR", price: 890_000 }],
  ["HubAccepted", HubAcceptedSchema, { hubId: "h-2", status: "ACTIVE", price: 0 }, { hubId: "h-2", status: "OPEN", price: 0 }],
  ["Audit", AuditSchema, audit({ status: "PENDING_PAYMENT", result: null, completedAt: null }), { ...audit(), result: { ...auditResult(), trafficStars: "5" } }],
  ["AuditAccepted", AuditAcceptedSchema, { auditId: "a-1", status: "PENDING_PAYMENT", cost: 50_000 }, { auditId: "a-1", cost: 50_000 }],
  ["Airport", AirportSchema, { iata: "DXB", name: "Dubai", city: "Dubai", countryCode: "AE", latitude: 25.25, longitude: 55.36, runwayMeters: 4447 }, { iata: "DXB", name: "Dubai" }],
  ["MarketAirport", MarketAirportSchema, DXB, { ...DXB, annualPassengers: undefined }],
  ["Continent", ContinentSchema, CONTINENTS[0], { ...CONTINENTS[0], code: "XX" }],
  ["Country", CountrySchema, EU_COUNTRIES[0], { ...EU_COUNTRIES[0], airports: null }]
];

describe("network and world response schemas", () => {
  it.each(cases)("%s accepts a valid sample", (_name, schema, valid) => {
    expect(schema.safeParse(valid).success).toBe(true);
  });

  it.each(cases)("%s rejects an invalid sample", (_name, schema, _valid, invalid) => {
    expect(schema.safeParse(invalid).success).toBe(false);
  });

  it("accepts a cancel reason the client has no words for (the contract types it as a string)", () => {
    expect(RouteViewSchema.safeParse(routeView({ status: "CANCELLED", cancelReason: "wallet.frozen" })).success).toBe(true);
  });

  it("accepts a route without the additive round 4 fields", () => {
    const { hubId: _h, grossCost: _g, discountPercent: _d, ...older } = routeView();
    expect(RouteViewSchema.parse(older)).toEqual(older);
  });
});
