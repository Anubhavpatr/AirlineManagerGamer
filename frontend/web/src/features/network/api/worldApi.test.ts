import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { configureHttpClient } from "../../../shared/api/httpClient";
import { Airport, searchAirports } from "./worldApi";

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

/**
 * The airport search's query encoding. Reading an airport, continents, countries, country airports
 * and their 404 codes are pact interactions in worldApi.pact.test.ts (ADR 0034, P10-c).
 */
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
});
