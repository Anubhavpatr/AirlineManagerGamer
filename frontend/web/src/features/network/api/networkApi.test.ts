import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { configureHttpClient } from "../../../shared/api/httpClient";
import { closeRoute, getRoute, listRoutes, NETWORK_ERRORS, openRoute, RouteView } from "./networkApi";

const route: RouteView = {
  routeId: "r-1",
  from: "DXB",
  to: "LHR",
  status: "ACTIVE",
  cost: 1_250_000,
  distanceKm: 5_492,
  cancelReason: null,
  requestedAt: "2026-12-11T10:00:00Z",
  openedAt: "2026-12-11T10:00:01Z"
};

function respond(status: number, body?: unknown) {
  return vi.fn().mockResolvedValue(
    new Response(body === undefined ? null : JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } })
  );
}

beforeEach(() => configureHttpClient({ token: () => "jwt", onUnauthorized: () => {} }));
afterEach(() => vi.unstubAllGlobals());

describe("networkApi", () => {
  it("opens a route with POST /api/network/routes and returns the 202 body", async () => {
    const fetchMock = respond(202, { routeId: "r-1", status: "PENDING_PAYMENT", cost: 1_250_000 });
    vi.stubGlobal("fetch", fetchMock);

    await expect(openRoute({ from: "DXB", to: "LHR" })).resolves.toEqual({ routeId: "r-1", status: "PENDING_PAYMENT", cost: 1_250_000 });
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe("/api/network/routes");
    expect(init.method).toBe("POST");
    expect(init.headers.Authorization).toBe("Bearer jwt");
    expect(JSON.parse(init.body)).toEqual({ from: "DXB", to: "LHR" });
  });

  it("lists the player's routes, keeping nullable fields as null", async () => {
    const pending = { ...route, routeId: "r-2", status: "PENDING_PAYMENT", distanceKm: null, openedAt: null };
    const fetchMock = respond(200, [route, pending]);
    vi.stubGlobal("fetch", fetchMock);

    await expect(listRoutes()).resolves.toEqual([route, pending]);
    expect(fetchMock.mock.calls[0]![0]).toBe("/api/network/routes");
    expect(fetchMock.mock.calls[0]![1].method).toBe("GET");
  });

  it("reads one route by id", async () => {
    const fetchMock = respond(200, route);
    vi.stubGlobal("fetch", fetchMock);

    await expect(getRoute("r-1")).resolves.toEqual(route);
    expect(fetchMock.mock.calls[0]![0]).toBe("/api/network/routes/r-1");
  });

  it("closes a route with DELETE and resolves on 204", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetchMock);

    await expect(closeRoute("r-1")).resolves.toBeUndefined();
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe("/api/network/routes/r-1");
    expect(init.method).toBe("DELETE");
    expect(init.body).toBeUndefined();
  });

  it.each([
    [400, NETWORK_ERRORS.sameAirport],
    [404, NETWORK_ERRORS.airportNotFound],
    [409, NETWORK_ERRORS.routeExists]
  ])("maps a %i ProblemDetail on open to ApiError with code %s", async (status, code) => {
    vi.stubGlobal("fetch", respond(status, { title: "Rejected", detail: "Server says no", code }));

    const error = await openRoute({ from: "DXB", to: "DXB" }).catch((e) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status, code, detail: "Server says no" });
  });

  it("maps close and read errors to their codes", async () => {
    vi.stubGlobal("fetch", respond(409, { detail: "Route is not active", code: NETWORK_ERRORS.routeNotActive }));
    await expect(closeRoute("r-1")).rejects.toMatchObject({ status: 409, code: "network.route_not_active" });

    vi.stubGlobal("fetch", respond(404, { detail: "No route", code: NETWORK_ERRORS.routeNotFound }));
    await expect(getRoute("nope")).rejects.toMatchObject({ status: 404, code: "network.route_not_found" });
  });
});
