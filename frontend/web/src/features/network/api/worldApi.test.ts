import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { configureHttpClient } from "../../../shared/api/httpClient";
import { CONTINENTS, EU_COUNTRIES, LHR, MAN } from "../testing/fixtures";
import { Airport, getAirport, listContinents, listCountries, listCountryAirports, searchAirports, WORLD_ERRORS } from "./worldApi";

const dxb: Airport = {
  iata: "DXB",
  name: "Dubai International",
  city: "Dubai",
  countryCode: "AE",
  latitude: 25.2532,
  longitude: 55.3657,
  runwayMeters: 4447
};

function respond(status: number, body: unknown) {
  return vi.fn().mockResolvedValue(new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } }));
}

beforeEach(() => configureHttpClient({ token: () => "jwt", onUnauthorized: () => {} }));
afterEach(() => vi.unstubAllGlobals());

describe("worldApi", () => {
  it("searches airports with an encoded q and the token", async () => {
    const fetchMock = respond(200, [dxb]);
    vi.stubGlobal("fetch", fetchMock);

    await expect(searchAirports("São & 50%")).resolves.toEqual([dxb]);
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe("/api/world/airports?q=S%C3%A3o%20%26%2050%25");
    expect(init.method).toBe("GET");
    expect(init.headers.Authorization).toBe("Bearer jwt");
  });

  it("reads one airport by IATA code", async () => {
    const fetchMock = respond(200, dxb);
    vi.stubGlobal("fetch", fetchMock);

    await expect(getAirport("DXB")).resolves.toEqual(dxb);
    expect(fetchMock.mock.calls[0]![0]).toBe("/api/world/airports/DXB");
  });

  it("maps an unknown airport to world.airport_not_found", async () => {
    vi.stubGlobal("fetch", respond(404, { detail: "No airport XYZ", code: WORLD_ERRORS.airportNotFound }));
    await expect(getAirport("XYZ")).rejects.toMatchObject({ status: 404, code: "world.airport_not_found" });
  });

  it("lists continents with their counts", async () => {
    const fetchMock = respond(200, CONTINENTS);
    vi.stubGlobal("fetch", fetchMock);

    await expect(listContinents()).resolves.toEqual(CONTINENTS);
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe("/api/world/continents");
    expect(init.method).toBe("GET");
    expect(init.headers.Authorization).toBe("Bearer jwt");
  });

  it("lists the countries of a continent", async () => {
    const fetchMock = respond(200, EU_COUNTRIES);
    vi.stubGlobal("fetch", fetchMock);

    await expect(listCountries("EU")).resolves.toEqual(EU_COUNTRIES);
    expect(fetchMock.mock.calls[0]![0]).toBe("/api/world/continents/EU/countries");
  });

  it("lists a country's airports with the market fields", async () => {
    const fetchMock = respond(200, [LHR, MAN]);
    vi.stubGlobal("fetch", fetchMock);

    const airports = await listCountryAirports("GB");
    expect(fetchMock.mock.calls[0]![0]).toBe("/api/world/countries/GB/airports");
    expect(airports[0]).toMatchObject({ iata: "LHR", countryName: "United Kingdom", continent: "EU", annualPassengers: 79_000_000, trafficStars: 5, taxPerFlight: 4_450 });
  });

  it("maps unknown continent and country codes to their ProblemDetail codes", async () => {
    vi.stubGlobal("fetch", respond(404, { detail: "No continent", code: WORLD_ERRORS.continentNotFound }));
    await expect(listCountries("EU")).rejects.toMatchObject({ status: 404, code: "world.continent_not_found" });

    vi.stubGlobal("fetch", respond(404, { detail: "No country", code: WORLD_ERRORS.countryNotFound }));
    await expect(listCountryAirports("ZZ")).rejects.toMatchObject({ status: 404, code: "world.country_not_found" });
  });
});
