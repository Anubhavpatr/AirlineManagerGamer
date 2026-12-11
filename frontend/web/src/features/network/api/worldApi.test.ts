import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { configureHttpClient } from "../../../shared/api/httpClient";
import { Airport, getAirport, searchAirports, WORLD_ERRORS } from "./worldApi";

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
});
