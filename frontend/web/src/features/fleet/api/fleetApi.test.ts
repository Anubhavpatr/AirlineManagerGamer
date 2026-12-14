import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { configureHttpClient } from "../../../shared/api/httpClient";
import { aircraftFixture, modelFixture } from "../testing/fixtures";
import { getAircraft, listAircraft, listModels } from "./fleetApi";


function respond(status: number, body?: unknown) {
  // A fresh Response per call: a body can be read only once.
  return vi.fn(async () => new Response(body === undefined ? null : JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } }));
}

function lastCall(fetchMock: ReturnType<typeof respond>) {
  const [url, init] = fetchMock.mock.calls[fetchMock.mock.calls.length - 1] as unknown as [string, RequestInit & { headers: Record<string, string>; body?: string }];
  return { url, method: init.method, body: init.body ? (JSON.parse(init.body) as unknown) : undefined, auth: init.headers.Authorization };
}

beforeEach(() => configureHttpClient({ token: () => "jwt", onUnauthorized: () => {} }));
afterEach(() => vi.unstubAllGlobals());

/**
 * The catalogue's encoded `routeId` and a fleet list whose aircraft has no assignment. Ordering, cabin,
 * assignment, unassignment, checks and the mapped codes are interactions in fleetApi.pact.test.ts
 * (ADR 0034, P10-c).
 */
describe("fleetApi", () => {
  it("lists models without a route, and with ?routeId= (encoded)", async () => {
    const model = { ...modelFixture, fits: null, maxWeeklyRotations: null };
    const fetchMock = respond(200, [model]);
    vi.stubGlobal("fetch", fetchMock);

    await expect(listModels()).resolves.toEqual([model]);
    expect(lastCall(fetchMock)).toMatchObject({ url: "/api/fleet/models", method: "GET", auth: "Bearer jwt" });

    await listModels("r 1/2");
    expect(lastCall(fetchMock).url).toBe("/api/fleet/models?routeId=r%201%2F2");
  });

  it("lists and reads aircraft, keeping nullable fields as null", async () => {
    const fetchMock = respond(200, [aircraftFixture]);
    vi.stubGlobal("fetch", fetchMock);
    const [first] = await listAircraft();
    expect(first).toEqual(aircraftFixture);
    expect(first!.assignment).toBeNull();
    expect(lastCall(fetchMock)).toMatchObject({ url: "/api/fleet/aircraft", method: "GET" });

    vi.stubGlobal("fetch", respond(200, aircraftFixture));
    await expect(getAircraft("a-1")).resolves.toEqual(aircraftFixture);
  });
});
