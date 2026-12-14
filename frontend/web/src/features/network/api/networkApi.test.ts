import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { configureHttpClient } from "../../../shared/api/httpClient";
import { listRoutes, RouteView } from "./networkApi";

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

/**
 * A route list whose pending route has no distance yet: the schema still accepts `distanceKm: null`,
 * which network-service no longer sends (a primitive), so no pact interaction can cover it. Opening,
 * reading, closing a route and their error codes are interactions in networkApi.pact.test.ts
 * (ADR 0034, P10-c).
 */
describe("networkApi", () => {
  it("lists the player's routes, keeping nullable fields as null", async () => {
    const pending = { ...route, routeId: "r-2", status: "PENDING_PAYMENT", distanceKm: null, openedAt: null };
    const fetchMock = respond(200, [route, pending]);
    vi.stubGlobal("fetch", fetchMock);

    await expect(listRoutes()).resolves.toEqual([route, pending]);
    expect(fetchMock.mock.calls[0]![0]).toBe("/api/network/routes");
    expect(fetchMock.mock.calls[0]![1].method).toBe("GET");
  });
});
