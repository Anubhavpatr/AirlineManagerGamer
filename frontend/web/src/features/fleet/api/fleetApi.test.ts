import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { configureHttpClient } from "../../../shared/api/httpClient";
import { aircraftFixture, modelFixture } from "../testing/fixtures";
import {
  assignAircraft,
  buyAircraft,
  FLEET_ERRORS,
  getAircraft,
  listAircraft,
  listModels,
  reconfigureCabin,
  requestCheck,
  unassignAircraft
} from "./fleetApi";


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

  it("buys an aircraft with POST and returns the 202 body", async () => {
    const fetchMock = respond(202, { aircraftId: "a-1", status: "PENDING_PAYMENT", price: 40_000_000 });
    vi.stubGlobal("fetch", fetchMock);

    await expect(buyAircraft({ modelId: "AM-220", economy: 150, business: 12, first: 0 })).resolves.toEqual({
      aircraftId: "a-1",
      status: "PENDING_PAYMENT",
      price: 40_000_000
    });
    expect(lastCall(fetchMock)).toEqual({
      url: "/api/fleet/aircraft",
      method: "POST",
      auth: "Bearer jwt",
      body: { modelId: "AM-220", economy: 150, business: 12, first: 0 }
    });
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

  it("sends cabin, assignment, unassign and check commands to the right paths", async () => {
    let fetchMock = respond(200, aircraftFixture);
    vi.stubGlobal("fetch", fetchMock);
    await reconfigureCabin("a-1", { economy: 100, business: 20, first: 4 });
    expect(lastCall(fetchMock)).toMatchObject({ url: "/api/fleet/aircraft/a-1/cabin", method: "PUT", body: { economy: 100, business: 20, first: 4 } });

    await assignAircraft("a-1", { routeId: "r-1", weeklyRotations: 7 });
    expect(lastCall(fetchMock)).toMatchObject({ url: "/api/fleet/aircraft/a-1/assignment", method: "PUT", body: { routeId: "r-1", weeklyRotations: 7 } });

    fetchMock = respond(204);
    vi.stubGlobal("fetch", fetchMock);
    await expect(unassignAircraft("a-1")).resolves.toBeUndefined();
    expect(lastCall(fetchMock)).toMatchObject({ url: "/api/fleet/aircraft/a-1/assignment", method: "DELETE" });

    fetchMock = respond(202, { aircraftId: "a-1", check: "D", cost: 900_000 });
    vi.stubGlobal("fetch", fetchMock);
    await expect(requestCheck("a-1", "D")).resolves.toEqual({ aircraftId: "a-1", check: "D", cost: 900_000 });
    expect(lastCall(fetchMock)).toMatchObject({ url: "/api/fleet/aircraft/a-1/checks", method: "POST", body: { type: "D" } });
  });

  it("turns a ProblemDetail into an ApiError with its code", async () => {
    vi.stubGlobal("fetch", respond(409, { title: "Conflict", detail: "Too far", code: FLEET_ERRORS.outOfRange }));
    const error = await assignAircraft("a-1", { routeId: "r-1", weeklyRotations: 1 }).catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 409, code: "fleet.out_of_range", detail: "Too far" });
  });
});
