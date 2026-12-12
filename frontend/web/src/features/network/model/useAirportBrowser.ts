import { useCallback, useState } from "react";
import { useQuery, UseQueryResult } from "@tanstack/react-query";
import { ApiError } from "../../../shared/api/ApiError";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { Continent, Country, listContinents, listCountries, listCountryAirports, MarketAirport } from "../api/worldApi";
import { errorMessage } from "./messages";
import { worldKeys } from "./queryKeys";

export type Loadable<T> = { status: "loading" } | { status: "ready"; data: T } | { status: "error"; message: string };

/** Where the player is in the world: all continents, one continent's countries, or one country's airports. */
export type BrowserStep =
  | { level: "continents" }
  | { level: "countries"; continent: Continent }
  | { level: "airports"; continent: Continent; country: Country };

export interface AirportBrowserModel {
  step: BrowserStep;
  continents: Loadable<Continent[]>;
  /** The current continent's countries (meaningful from the "countries" step on). */
  countries: Loadable<Country[]>;
  /** The current country's airports, busiest first (meaningful on the "airports" step). */
  airports: Loadable<MarketAirport[]>;
  openContinent: (continent: Continent) => void;
  openCountry: (country: Country) => void;
  /** Breadcrumb: back to all continents, or to the current continent's countries. */
  back: (level: "continents" | "countries") => void;
  /** Reloads whatever failed on the current step. */
  retry: () => void;
}

function toLoadable<T>(query: UseQueryResult<T>, fallback: string): Loadable<T> {
  if (query.data !== undefined) return { status: "ready", data: query.data };
  if (query.isError && !query.isFetching) {
    return { status: "error", message: query.error instanceof ApiError ? errorMessage(query.error) : fallback };
  }
  return { status: "loading" };
}

/**
 * World market data for the airport browser: continents on mount, a continent's countries and a
 * country's airports when opened, one `useQuery` each. It is reference data (`staleTime`
 * Infinity), so every answer is cached for the life of the app and shared by every browser.
 */
export function useAirportBrowser(): AirportBrowserModel {
  const [step, setStep] = useState<BrowserStep>({ level: "continents" });
  const continentCode = step.level === "continents" ? null : step.continent.code;
  const countryCode = step.level === "airports" ? step.country.code : null;

  const continents = useQuery({ queryKey: worldKeys.continents(), queryFn: listContinents, staleTime: STALE_TIME.reference });
  const countries = useQuery({
    queryKey: worldKeys.countries(continentCode ?? ""),
    queryFn: () => listCountries(continentCode!),
    enabled: continentCode !== null,
    staleTime: STALE_TIME.reference
  });
  const airports = useQuery({
    queryKey: worldKeys.airports(countryCode ?? ""),
    queryFn: () => listCountryAirports(countryCode!),
    enabled: countryCode !== null,
    staleTime: STALE_TIME.reference
  });

  const openContinent = useCallback((continent: Continent) => setStep({ level: "countries", continent }), []);
  const openCountry = useCallback(
    (country: Country) => setStep((s) => (s.level === "continents" ? s : { level: "airports", continent: s.continent, country })),
    []
  );
  const back = useCallback(
    (level: "continents" | "countries") =>
      setStep((s) => (level === "continents" || s.level === "continents" ? { level: "continents" } : { level: "countries", continent: s.continent })),
    []
  );

  const failed = [continents, countries, airports].filter((q) => q.isError);
  const retry = () => failed.forEach((q) => void q.refetch());

  return {
    step,
    continents: toLoadable(continents, "Could not load the continents."),
    countries: toLoadable(countries, "Could not load the countries."),
    airports: toLoadable(airports, "Could not load the airports."),
    openContinent,
    openCountry,
    back,
    retry
  };
}
