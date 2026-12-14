// @vitest-environment node
import { MatchersV3 } from "@pact-foundation/pact";
import { describe, expect, it } from "vitest";
import {
  authHeaders,
  JSON_HEADERS,
  playerState,
  problem,
  PROBLEM_HEADERS,
  useMockServer,
  webPact
} from "../../../shared/testing/pact/webPact";
import {
  buyHub,
  closeRoute,
  getAudit,
  getRoute,
  listAudits,
  listHubs,
  listRoutes,
  NETWORK_ERRORS,
  openRoute,
  quoteHub,
  quoteRoute,
  requestAudit
} from "./networkApi";

/**
 * Consumer pact `web` -> `network-service` (ADR 0034): routes, route quotes, hubs and audits. One
 * interaction per nullable field the screens read (`openedAt`/`cancelReason` of a cancelled route,
 * `activeAt` of a pending hub, `result`/`completedAt` of a pending audit) and per error code the
 * network messages map, on the endpoint that answers it.
 */
const { boolean, eachLike, integer, regex, string } = MatchersV3;
const pact = webPact("network-service");

const ROUTE_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e11";
const HUB_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e22";
const AUDIT_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e33";
const INSTANT = regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z", "2026-12-11T10:00:00Z");
const ROUTE_STATUS = (s: string) => regex("PENDING_PAYMENT|ACTIVE|CANCELLED|CLOSED", s);
const HUB_STATUS = (s: string) => regex("PENDING_PAYMENT|ACTIVE|CANCELLED", s);
const AUDIT_STATUS = (s: string) => regex("PENDING_PAYMENT|COMPLETED|CANCELLED", s);

const activeRoute = {
  routeId: string(ROUTE_ID),
  hubId: string(HUB_ID),
  from: string("DXB"),
  to: string("LHR"),
  status: ROUTE_STATUS("ACTIVE"),
  cost: integer(450000),
  grossCost: integer(500000),
  discountPercent: integer(10),
  distanceKm: integer(5493),
  cancelReason: null,
  requestedAt: INSTANT,
  openedAt: INSTANT
};
const activeHub = {
  hubId: string(HUB_ID),
  iata: string("DXB"),
  name: string("Dubai International Airport"),
  city: string("Dubai"),
  countryCode: string("AE"),
  status: HUB_STATUS("ACTIVE"),
  price: integer(0),
  free: boolean(true),
  runwayCategory: integer(9),
  annualPassengers: integer(92000000),
  taxPerFlight: integer(1840),
  routeCount: integer(1),
  totalRouteKm: integer(5493),
  cancelReason: null,
  requestedAt: INSTANT,
  activeAt: INSTANT
};
const completedAudit = {
  auditId: string(AUDIT_ID),
  from: string("DXB"),
  to: string("LHR"),
  status: AUDIT_STATUS("COMPLETED"),
  cost: integer(25000),
  cancelReason: null,
  requestedAt: INSTANT,
  completedAt: INSTANT,
  result: {
    distanceKm: integer(5493),
    routeCategory: integer(3),
    trafficStars: integer(5),
    taxPerFlight: integer(1840),
    demandEconomy: integer(1200),
    demandBusiness: integer(150),
    demandFirst: integer(20),
    grossPrice: integer(500000),
    discountPercent: integer(10),
    price: integer(450000)
  }
};

function call(state: string, description: string, method: string, path: string, options: { body?: unknown; query?: Record<string, string> } = {}) {
  return pact
    .addInteraction()
    .given(playerState(state))
    .uponReceiving(description)
    .withRequest(method, path, (b) => {
      if (options.query) b.query(options.query);
      b.headers(authHeaders(options.body !== undefined));
      if (options.body !== undefined) b.jsonBody(options.body);
    });
}

function errorCase(state: string, description: string, method: string, path: string, status: number, code: string, run: () => Promise<unknown>, options: { body?: unknown; query?: Record<string, string> } = {}) {
  return call(state, `${description}: ${code}`, method, path, options)
    .willRespondWith(status, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(code)))
    .executeTest(async (server) => {
      useMockServer(server);
      await expect(run()).rejects.toMatchObject({ status, code });
    });
}

describe("web -> network-service: routes", () => {
  it("GET routes", async () => {
    await call("has an active route DXB-LHR", "GET /api/network/routes", "GET", "/api/network/routes")
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(eachLike(activeRoute, 1)))
      .executeTest(async (server) => {
        useMockServer(server);
        const [route] = await listRoutes();
        expect(route).toMatchObject({ routeId: ROUTE_ID, hubId: HUB_ID, status: "ACTIVE", cancelReason: null, openedAt: "2026-12-11T10:00:00Z" });
      });
  });

  it("GET route", async () => {
    await call("has an active route DXB-LHR", "GET /api/network/routes/{routeId}", "GET", `/api/network/routes/${ROUTE_ID}`)
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(activeRoute))
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await getRoute(ROUTE_ID)).distanceKm).toBe(5493);
      });
  });

  it("GET route: openedAt null (cancelled)", async () => {
    await call("has a cancelled route DXB-LHR", "GET /api/network/routes/{routeId}: openedAt null", "GET", `/api/network/routes/${ROUTE_ID}`)
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody({ ...activeRoute, status: ROUTE_STATUS("CANCELLED"), cancelReason: string("wallet.insufficient_funds"), openedAt: null })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const route = await getRoute(ROUTE_ID);
        expect(route).toMatchObject({ status: "CANCELLED", cancelReason: "wallet.insufficient_funds", openedAt: null });
      });
  });

  it("GET route: network.route_not_found", async () => {
    const missing = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e99";
    await errorCase("has an active route DXB-LHR", "GET /api/network/routes/{routeId}", "GET", `/api/network/routes/${missing}`, 404, NETWORK_ERRORS.routeNotFound, () => getRoute(missing));
  });

  it("POST routes", async () => {
    await call("has a hub at DXB", "POST /api/network/routes", "POST", "/api/network/routes", { body: { from: "DXB", to: "LHR" } })
      .willRespondWith(202, (b) =>
        b.headers(JSON_HEADERS).jsonBody({ routeId: string(ROUTE_ID), status: ROUTE_STATUS("PENDING_PAYMENT"), cost: integer(450000), grossCost: integer(500000), discountPercent: integer(10) })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await openRoute({ from: "DXB", to: "LHR" })).toEqual({ routeId: ROUTE_ID, status: "PENDING_PAYMENT", cost: 450000, grossCost: 500000, discountPercent: 10 });
      });
  });

  const openErrors = [
    { code: NETWORK_ERRORS.sameAirport, status: 400, to: "DXB" },
    { code: NETWORK_ERRORS.airportNotFound, status: 404, to: "ZZZ" },
    { code: NETWORK_ERRORS.routeExists, status: 409, to: "LHR" },
    { code: NETWORK_ERRORS.tooClose, status: 400, to: "SHJ" },
    { code: NETWORK_ERRORS.hubRequired, status: 409, to: "CDG", from: "JFK" }
  ];
  for (const e of openErrors) {
    it(`POST routes: ${e.code}`, async () => {
      const body = { from: e.from ?? "DXB", to: e.to };
      await errorCase("cannot open some routes", "POST /api/network/routes", "POST", "/api/network/routes", e.status, e.code, () => openRoute(body), { body });
    });
  }

  it("DELETE route", async () => {
    await call("has an active route DXB-LHR", "DELETE /api/network/routes/{routeId}", "DELETE", `/api/network/routes/${ROUTE_ID}`)
      .willRespondWith(204)
      .executeTest(async (server) => {
        useMockServer(server);
        await expect(closeRoute(ROUTE_ID)).resolves.toBeUndefined();
      });
  });

  it("DELETE route: network.route_not_active", async () => {
    await errorCase("has a cancelled route DXB-LHR", "DELETE /api/network/routes/{routeId}", "DELETE", `/api/network/routes/${ROUTE_ID}`, 409, NETWORK_ERRORS.routeNotActive, () => closeRoute(ROUTE_ID));
  });

  it("GET route quote", async () => {
    await call("has a hub at DXB", "GET /api/network/routes/quote", "GET", "/api/network/routes/quote", { query: { from: "DXB", to: "LHR" } })
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody({
          from: string("DXB"),
          to: string("LHR"),
          distanceKm: integer(5493),
          grossPrice: integer(500000),
          discountPercent: integer(10),
          price: integer(450000),
          routesOpenedAtHub: integer(1),
          nextDiscountPercent: integer(20)
        })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await quoteRoute("DXB", "LHR")).toMatchObject({ price: 450000, routesOpenedAtHub: 1, nextDiscountPercent: 20 });
      });
  });

  const quoteErrors = [
    { code: NETWORK_ERRORS.hubRequired, status: 409, from: "JFK", to: "LHR" },
    { code: NETWORK_ERRORS.tooClose, status: 400, from: "DXB", to: "SHJ" }
  ];
  for (const e of quoteErrors) {
    it(`GET route quote: ${e.code}`, async () => {
      await errorCase("cannot open some routes", "GET /api/network/routes/quote", "GET", "/api/network/routes/quote", e.status, e.code, () => quoteRoute(e.from, e.to), { query: { from: e.from, to: e.to } });
    });
  }
});

describe("web -> network-service: hubs", () => {
  it("GET hubs", async () => {
    await call("has a hub at DXB", "GET /api/network/hubs", "GET", "/api/network/hubs")
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(eachLike(activeHub, 1)))
      .executeTest(async (server) => {
        useMockServer(server);
        const [hub] = await listHubs();
        expect(hub).toMatchObject({ hubId: HUB_ID, iata: "DXB", status: "ACTIVE", free: true, activeAt: "2026-12-11T10:00:00Z" });
      });
  });

  it("GET hubs: activeAt null", async () => {
    await call("has a hub at LHR waiting for payment", "GET /api/network/hubs: activeAt null", "GET", "/api/network/hubs")
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody(eachLike({ ...activeHub, iata: string("LHR"), status: HUB_STATUS("PENDING_PAYMENT"), free: boolean(false), price: integer(3000000), activeAt: null }, 1))
      )
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await listHubs())[0]).toMatchObject({ status: "PENDING_PAYMENT", activeAt: null });
      });
  });

  it("GET hub quote", async () => {
    await call("has a hub at DXB", "GET /api/network/hubs/quote", "GET", "/api/network/hubs/quote", { query: { iata: "LHR" } })
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody({ iata: string("LHR"), price: integer(3000000), free: boolean(false), hubsOwned: integer(1) }))
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await quoteHub("LHR")).toEqual({ iata: "LHR", price: 3000000, free: false, hubsOwned: 1 });
      });
  });

  it("POST hubs", async () => {
    await call("has a hub at DXB", "POST /api/network/hubs", "POST", "/api/network/hubs", { body: { iata: "LHR" } })
      .willRespondWith(202, (b) => b.headers(JSON_HEADERS).jsonBody({ hubId: string(HUB_ID), status: HUB_STATUS("PENDING_PAYMENT"), price: integer(3000000) }))
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await buyHub("LHR")).toEqual({ hubId: HUB_ID, status: "PENDING_PAYMENT", price: 3000000 });
      });
  });

  it("POST hubs: network.hub_exists", async () => {
    await errorCase("has a hub at DXB", "POST /api/network/hubs", "POST", "/api/network/hubs", 409, NETWORK_ERRORS.hubExists, () => buyHub("DXB"), { body: { iata: "DXB" } });
  });
});

describe("web -> network-service: audits", () => {
  it("POST audits", async () => {
    await call("has a hub at DXB", "POST /api/network/audits", "POST", "/api/network/audits", { body: { from: "DXB", to: "LHR" } })
      .willRespondWith(202, (b) => b.headers(JSON_HEADERS).jsonBody({ auditId: string(AUDIT_ID), status: AUDIT_STATUS("PENDING_PAYMENT"), cost: integer(25000) }))
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await requestAudit({ from: "DXB", to: "LHR" })).toEqual({ auditId: AUDIT_ID, status: "PENDING_PAYMENT", cost: 25000 });
      });
  });

  it("POST audits: network.hub_required", async () => {
    const body = { from: "JFK", to: "LHR" };
    await errorCase("cannot open some routes", "POST /api/network/audits", "POST", "/api/network/audits", 409, NETWORK_ERRORS.hubRequired, () => requestAudit(body), { body });
  });

  it("GET audits", async () => {
    await call("has a completed audit DXB-LHR", "GET /api/network/audits", "GET", "/api/network/audits", { query: { from: "DXB", to: "LHR" } })
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(eachLike(completedAudit, 1)))
      .executeTest(async (server) => {
        useMockServer(server);
        const [audit] = await listAudits("DXB", "LHR");
        expect(audit.result).toMatchObject({ demandEconomy: 1200, price: 450000 });
      });
  });

  it("GET audit: result null", async () => {
    await call("has an audit DXB-LHR waiting for payment", "GET /api/network/audits/{auditId}: result null", "GET", `/api/network/audits/${AUDIT_ID}`)
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody({ ...completedAudit, status: AUDIT_STATUS("PENDING_PAYMENT"), completedAt: null, result: null })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await getAudit(AUDIT_ID)).toMatchObject({ status: "PENDING_PAYMENT", completedAt: null, result: null });
      });
  });

  it("GET audit: network.audit_not_found", async () => {
    const missing = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e98";
    await errorCase("has a completed audit DXB-LHR", "GET /api/network/audits/{auditId}", "GET", `/api/network/audits/${missing}`, 404, NETWORK_ERRORS.auditNotFound, () => getAudit(missing));
  });
});
