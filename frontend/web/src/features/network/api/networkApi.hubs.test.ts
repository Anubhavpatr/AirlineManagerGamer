import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { configureHttpClient } from "../../../shared/api/httpClient";
import { audit, hub, hubQuote, routeQuote, routeView } from "../testing/fixtures";
import { buyHub, getAudit, listAudits, listHubs, listRoutes, NETWORK_ERRORS, openRoute, quoteHub, quoteRoute, requestAudit } from "./networkApi";

function respond(status: number, body?: unknown) {
  return vi.fn().mockResolvedValue(
    new Response(body === undefined ? null : JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } })
  );
}

beforeEach(() => configureHttpClient({ token: () => "jwt", onUnauthorized: () => {} }));
afterEach(() => vi.unstubAllGlobals());

describe("networkApi: hubs", () => {
  it("lists the player's hubs", async () => {
    const pending = hub({ hubId: "h-2", iata: "LHR", status: "PENDING_PAYMENT", free: false, price: 890_000, activeAt: null });
    const fetchMock = respond(200, [hub(), pending]);
    vi.stubGlobal("fetch", fetchMock);

    await expect(listHubs()).resolves.toEqual([hub(), pending]);
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe("/api/network/hubs");
    expect(init.method).toBe("GET");
    expect(init.headers.Authorization).toBe("Bearer jwt");
  });

  it("quotes a hub by IATA code", async () => {
    const fetchMock = respond(200, hubQuote("LHR", 890_000));
    vi.stubGlobal("fetch", fetchMock);

    await expect(quoteHub("LHR")).resolves.toEqual({ iata: "LHR", price: 890_000, free: false, hubsOwned: 1 });
    expect(fetchMock.mock.calls[0]![0]).toBe("/api/network/hubs/quote?iata=LHR");
  });

  it("buys a hub with POST and returns the 202 body", async () => {
    const fetchMock = respond(202, { hubId: "h-1", status: "ACTIVE", price: 0 });
    vi.stubGlobal("fetch", fetchMock);

    await expect(buyHub("DXB")).resolves.toEqual({ hubId: "h-1", status: "ACTIVE", price: 0 });
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe("/api/network/hubs");
    expect(init.method).toBe("POST");
    expect(JSON.parse(init.body)).toEqual({ iata: "DXB" });
  });

  it("maps network.hub_exists to ApiError", async () => {
    vi.stubGlobal("fetch", respond(409, { detail: "Hub exists", code: NETWORK_ERRORS.hubExists }));
    const error = await buyHub("DXB").catch((e) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 409, code: "network.hub_exists" });
  });
});

describe("networkApi: route quote and round 4 route fields", () => {
  it("quotes a route with encoded from and to", async () => {
    const fetchMock = respond(200, routeQuote("LHR"));
    vi.stubGlobal("fetch", fetchMock);

    await expect(quoteRoute("DXB", "LHR")).resolves.toEqual(routeQuote("LHR"));
    expect(fetchMock.mock.calls[0]![0]).toBe("/api/network/routes/quote?from=DXB&to=LHR");
  });

  it.each([
    [409, NETWORK_ERRORS.hubRequired],
    [400, NETWORK_ERRORS.tooClose]
  ])("maps a %i quote rejection to %s", async (status, code) => {
    vi.stubGlobal("fetch", respond(status, { detail: "No", code }));
    await expect(quoteRoute("LGW", "LHR")).rejects.toMatchObject({ status, code });
  });

  it("keeps the new route fields from the list and the 202", async () => {
    vi.stubGlobal("fetch", respond(200, [routeView()]));
    const [listed] = await listRoutes();
    expect(listed).toMatchObject({ hubId: "h-1", grossCost: 599_200, discountPercent: 70 });

    vi.stubGlobal("fetch", respond(202, { routeId: "r-2", status: "PENDING_PAYMENT", cost: 179_760, grossCost: 599_200, discountPercent: 70 }));
    await expect(openRoute({ from: "DXB", to: "LHR" })).resolves.toEqual({
      routeId: "r-2",
      status: "PENDING_PAYMENT",
      cost: 179_760,
      grossCost: 599_200,
      discountPercent: 70
    });
  });
});

describe("networkApi: audits", () => {
  it("requests an audit with POST and returns the 202 body", async () => {
    const fetchMock = respond(202, { auditId: "a-1", status: "PENDING_PAYMENT", cost: 50_000 });
    vi.stubGlobal("fetch", fetchMock);

    await expect(requestAudit({ from: "DXB", to: "LHR" })).resolves.toEqual({ auditId: "a-1", status: "PENDING_PAYMENT", cost: 50_000 });
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe("/api/network/audits");
    expect(init.method).toBe("POST");
    expect(JSON.parse(init.body)).toEqual({ from: "DXB", to: "LHR" });
  });

  it("lists the audits of a pair and reads one, keeping a null result", async () => {
    const pending = audit({ auditId: "a-2", status: "PENDING_PAYMENT", completedAt: null, result: null });
    const fetchMock = respond(200, [pending, audit()]);
    vi.stubGlobal("fetch", fetchMock);
    await expect(listAudits("DXB", "LHR")).resolves.toEqual([pending, audit()]);
    expect(fetchMock.mock.calls[0]![0]).toBe("/api/network/audits?from=DXB&to=LHR");

    const one = respond(200, pending);
    vi.stubGlobal("fetch", one);
    await expect(getAudit("a-2")).resolves.toEqual(pending);
    expect(one.mock.calls[0]![0]).toBe("/api/network/audits/a-2");
  });

  it("maps network.audit_not_found and network.hub_required", async () => {
    vi.stubGlobal("fetch", respond(404, { detail: "No audit", code: NETWORK_ERRORS.auditNotFound }));
    await expect(getAudit("nope")).rejects.toMatchObject({ status: 404, code: "network.audit_not_found" });

    vi.stubGlobal("fetch", respond(409, { detail: "Not a hub", code: NETWORK_ERRORS.hubRequired }));
    await expect(requestAudit({ from: "LGW", to: "LHR" })).rejects.toMatchObject({ status: 409, code: "network.hub_required" });
  });
});
