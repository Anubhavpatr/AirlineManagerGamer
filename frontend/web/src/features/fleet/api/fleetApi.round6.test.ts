import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { configureHttpClient } from "../../../shared/api/httpClient";
import { aircraft } from "../testing/fixtures";
import { getSaleQuote, sellAircraft, setSchedule } from "./fleetApi";

function respond(status: number, body?: unknown) {
  return vi.fn(async () => new Response(body === undefined ? null : JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } }));
}

function lastCall(fetchMock: ReturnType<typeof respond>) {
  const [url, init] = fetchMock.mock.calls[fetchMock.mock.calls.length - 1] as unknown as [string, RequestInit & { body?: string }];
  return { url, method: init.method, body: init.body ? (JSON.parse(init.body) as unknown) : undefined };
}

beforeEach(() => configureHttpClient({ token: () => "jwt", onUnauthorized: () => {} }));
afterEach(() => vi.unstubAllGlobals());

describe("fleetApi (round 6: sale and schedule)", () => {
  it("reads the sale quote", async () => {
    const quote = { value: 25_000_000, partsValue: 4_000_000, ageBand: 2, wear: 10 };
    const fetchMock = respond(200, quote);
    vi.stubGlobal("fetch", fetchMock);

    await expect(getSaleQuote("a/1")).resolves.toEqual(quote);
    expect(lastCall(fetchMock)).toMatchObject({ url: "/api/fleet/aircraft/a%2F1/sale-quote", method: "GET" });
  });

  it("sells with minValue and returns the 202 body", async () => {
    const fetchMock = respond(202, { aircraftId: "a-1", value: 25_000_000, requestId: "req-1" });
    vi.stubGlobal("fetch", fetchMock);

    await expect(sellAircraft("a-1", 25_000_000)).resolves.toEqual({ aircraftId: "a-1", value: 25_000_000, requestId: "req-1" });
    expect(lastCall(fetchMock)).toEqual({ url: "/api/fleet/aircraft/a-1/sale", method: "POST", body: { minValue: 25_000_000 } });
  });

  it("throws fleet.sale_value_changed as an ApiError with status 409", async () => {
    vi.stubGlobal("fetch", respond(409, { status: 409, code: "fleet.sale_value_changed", detail: "Value is now 24,000,000" }));
    const error = await sellAircraft("a-1", 25_000_000).catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 409, code: "fleet.sale_value_changed" });
  });

  it("replaces the schedule with PUT and parses the aircraft it answers", async () => {
    const answer = aircraft({ assignment: { routeId: "r-1", weeklyRotations: 2 }, departures: [0, 600], roundTripMinutes: 540, utilisation: 0.107 });
    const fetchMock = respond(200, answer);
    vi.stubGlobal("fetch", fetchMock);

    await expect(setSchedule("a-1", { routeId: "r-1", departures: [0, 600] })).resolves.toEqual(answer);
    expect(lastCall(fetchMock)).toEqual({ url: "/api/fleet/aircraft/a-1/schedule", method: "PUT", body: { routeId: "r-1", departures: [0, 600] } });
  });
});
