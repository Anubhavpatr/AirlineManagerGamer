import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError } from "../../../shared/api/ApiError";
import { Continent, Country, listContinents, listCountries, listCountryAirports, MarketAirport } from "../api/worldApi";
import { errorMessage } from "./messages";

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

const LOADING = { status: "loading" } as const;

function failure(e: unknown, fallback: string): { status: "error"; message: string } {
  return { status: "error", message: e instanceof ApiError ? errorMessage(e) : fallback };
}

/**
 * World market data for the airport browser: continents on mount, a continent's countries and a
 * country's airports when opened. Answers are cached for the life of the page (reference data),
 * and an answer for a step the player has already left is dropped.
 */
export function useAirportBrowser(): AirportBrowserModel {
  const [step, setStep] = useState<BrowserStep>({ level: "continents" });
  const [continents, setContinents] = useState<Loadable<Continent[]>>(LOADING);
  const [countries, setCountries] = useState<Loadable<Country[]>>(LOADING);
  const [airports, setAirports] = useState<Loadable<MarketAirport[]>>(LOADING);
  const [generation, setGeneration] = useState(0);
  const countryCache = useRef(new Map<string, Country[]>());
  const airportCache = useRef(new Map<string, MarketAirport[]>());

  useEffect(() => {
    let cancelled = false;
    setContinents((c) => (c.status === "ready" ? c : LOADING));
    listContinents()
      .then((data) => !cancelled && setContinents({ status: "ready", data }))
      .catch((e: unknown) => !cancelled && setContinents(failure(e, "Could not load the continents.")));
    return () => {
      cancelled = true;
    };
  }, [generation]);

  const continentCode = step.level === "continents" ? null : step.continent.code;
  useEffect(() => {
    if (!continentCode) return;
    const cached = countryCache.current.get(continentCode);
    if (cached) {
      setCountries({ status: "ready", data: cached });
      return;
    }
    let cancelled = false;
    setCountries(LOADING);
    listCountries(continentCode)
      .then((data) => {
        countryCache.current.set(continentCode, data);
        if (!cancelled) setCountries({ status: "ready", data });
      })
      .catch((e: unknown) => !cancelled && setCountries(failure(e, "Could not load the countries.")));
    return () => {
      cancelled = true;
    };
  }, [continentCode, generation]);

  const countryCode = step.level === "airports" ? step.country.code : null;
  useEffect(() => {
    if (!countryCode) return;
    const cached = airportCache.current.get(countryCode);
    if (cached) {
      setAirports({ status: "ready", data: cached });
      return;
    }
    let cancelled = false;
    setAirports(LOADING);
    listCountryAirports(countryCode)
      .then((data) => {
        airportCache.current.set(countryCode, data);
        if (!cancelled) setAirports({ status: "ready", data });
      })
      .catch((e: unknown) => !cancelled && setAirports(failure(e, "Could not load the airports.")));
    return () => {
      cancelled = true;
    };
  }, [countryCode, generation]);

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
  const retry = useCallback(() => setGeneration((g) => g + 1), []);

  return { step, continents, countries, airports, openContinent, openCountry, back, retry };
}
