import { request } from "../../../shared/api/httpClient";

/**
 * Mirrors world-service's AirportResponse (ADR 0005). Airports are read-only reference data.
 * Versioned with the backend: change both together.
 */
export interface Airport {
  /** Three letters A–Z. */
  iata: string;
  name: string;
  city: string;
  /** ISO 3166-1 alpha-2. */
  countryCode: string;
  latitude: number;
  longitude: number;
  runwayMeters: number;
  /**
   * Market fields (round 4, ADR 0014), additive. Optional here because search and get only carry
   * them once world-service has the round 4 data; `MarketAirport` has them required.
   */
  countryName?: string;
  continent?: ContinentCode;
  /** Passengers per year, whole number. */
  annualPassengers?: number;
  /** 1..5, from yearly passengers. */
  trafficStars?: number;
  /** Whole CASH units charged per flight. */
  taxPerFlight?: number;
  /** 1..10 from the runway length (ADR 0012, already served; optional here for older fixtures). */
  runwayCategory?: number;
}

/** The six continents of the game world. */
export type ContinentCode = "AF" | "AS" | "EU" | "NA" | "SA" | "OC";

/** An airport as the country list returns it: every market field present. */
export type MarketAirport = Airport & Required<Pick<Airport, "countryName" | "continent" | "annualPassengers" | "trafficStars" | "taxPerFlight" | "runwayCategory">>;

export interface Continent {
  code: ContinentCode;
  name: string;
  /** Number of countries with at least one airport. */
  countries: number;
  airports: number;
}

export interface Country {
  /** ISO 3166-1 alpha-2, the same as an airport's `countryCode`. */
  code: string;
  name: string;
  continent: ContinentCode;
  airports: number;
}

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
  return request<Airport[]>("GET", `/world/airports?q=${encodeURIComponent(q)}`);
}

export function getAirport(iata: string): Promise<Airport> {
  return request<Airport>("GET", `/world/airports/${encodeURIComponent(iata)}`);
}

/** Every continent with its country and airport counts. */
export function listContinents(): Promise<Continent[]> {
  return request<Continent[]>("GET", "/world/continents");
}

/** The continent's countries, sorted by name. Unknown code: `404 world.continent_not_found`. */
export function listCountries(continent: ContinentCode): Promise<Country[]> {
  return request<Country[]>("GET", `/world/continents/${encodeURIComponent(continent)}/countries`);
}

/** The country's airports, busiest first. Unknown code: `404 world.country_not_found`. */
export function listCountryAirports(countryCode: string): Promise<MarketAirport[]> {
  return request<MarketAirport[]>("GET", `/world/countries/${encodeURIComponent(countryCode)}/airports`);
}
