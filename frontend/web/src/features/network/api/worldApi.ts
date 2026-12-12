import { z } from "zod";
import { httpGet } from "../../../shared/api/httpClient";

/**
 * Mirrors world-service's AirportResponse (ADR 0005). Airports are read-only reference data.
 * Versioned with the backend: change both together. Every response is parsed with its schema.
 */

/** The six continents of the game world. */
export const ContinentCodeSchema = z.enum(["AF", "AS", "EU", "NA", "SA", "OC"]);
export type ContinentCode = z.infer<typeof ContinentCodeSchema>;

export const AirportSchema = z.object({
  /** Three letters A–Z. */
  iata: z.string(),
  name: z.string(),
  city: z.string(),
  /** ISO 3166-1 alpha-2. */
  countryCode: z.string(),
  latitude: z.number(),
  longitude: z.number(),
  runwayMeters: z.number(),
  /**
   * Market fields (round 4, ADR 0014), additive. Optional here because search and get only carry
   * them once world-service has the round 4 data; `MarketAirport` has them required.
   */
  countryName: z.string().optional(),
  continent: ContinentCodeSchema.optional(),
  /** Passengers per year, whole number. */
  annualPassengers: z.number().optional(),
  /** 1..5, from yearly passengers. */
  trafficStars: z.number().int().optional(),
  /** Whole CASH units charged per flight. */
  taxPerFlight: z.number().optional(),
  /** 1..10 from the runway length (ADR 0012, already served; optional here for older fixtures). */
  runwayCategory: z.number().int().optional()
});
export type Airport = z.infer<typeof AirportSchema>;

/** An airport as the country list returns it: every market field present. */
export const MarketAirportSchema = AirportSchema.required({
  countryName: true,
  continent: true,
  annualPassengers: true,
  trafficStars: true,
  taxPerFlight: true,
  runwayCategory: true
});
export type MarketAirport = z.infer<typeof MarketAirportSchema>;

export const ContinentSchema = z.object({
  code: ContinentCodeSchema,
  name: z.string(),
  /** Number of countries with at least one airport. */
  countries: z.number().int(),
  airports: z.number().int()
});
export type Continent = z.infer<typeof ContinentSchema>;

export const CountrySchema = z.object({
  /** ISO 3166-1 alpha-2, the same as an airport's `countryCode`. */
  code: z.string(),
  name: z.string(),
  continent: ContinentCodeSchema,
  airports: z.number().int()
});
export type Country = z.infer<typeof CountrySchema>;

/** Longest search the server accepts (`400 world.invalid_airport_search` beyond it). */
export const AIRPORT_SEARCH_MAX = 100;

export const WORLD_ERRORS = {
  invalidSearch: "world.invalid_airport_search",
  invalidIata: "world.invalid_iata",
  airportNotFound: "world.airport_not_found",
  continentNotFound: "world.continent_not_found",
  countryNotFound: "world.country_not_found"
} as const;

/** Airports whose name, city or IATA code contains `q` (case-insensitive), ordered by IATA code. */
export function searchAirports(q: string): Promise<Airport[]> {
  return httpGet(`/world/airports?q=${encodeURIComponent(q)}`, z.array(AirportSchema));
}

export function getAirport(iata: string): Promise<Airport> {
  return httpGet(`/world/airports/${encodeURIComponent(iata)}`, AirportSchema);
}

/** Every continent with its country and airport counts. */
export function listContinents(): Promise<Continent[]> {
  return httpGet("/world/continents", z.array(ContinentSchema));
}

/** The continent's countries, sorted by name. Unknown code: `404 world.continent_not_found`. */
export function listCountries(continent: ContinentCode): Promise<Country[]> {
  return httpGet(`/world/continents/${encodeURIComponent(continent)}/countries`, z.array(CountrySchema));
}

/** The country's airports, busiest first. Unknown code: `404 world.country_not_found`. */
export function listCountryAirports(countryCode: string): Promise<MarketAirport[]> {
  return httpGet(`/world/countries/${encodeURIComponent(countryCode)}/airports`, z.array(MarketAirportSchema));
}
