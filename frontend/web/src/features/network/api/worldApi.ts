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
}

/** Longest search the server accepts (`400 world.invalid_airport_search` beyond it). */
export const AIRPORT_SEARCH_MAX = 100;

export const WORLD_ERRORS = {
  invalidSearch: "world.invalid_airport_search",
  invalidIata: "world.invalid_iata",
  airportNotFound: "world.airport_not_found"
} as const;

/** Airports whose name, city or IATA code contains `q` (case-insensitive), ordered by IATA code. */
export function searchAirports(q: string): Promise<Airport[]> {
  return request<Airport[]>("GET", `/world/airports?q=${encodeURIComponent(q)}`);
}

export function getAirport(iata: string): Promise<Airport> {
  return request<Airport>("GET", `/world/airports/${encodeURIComponent(iata)}`);
}
