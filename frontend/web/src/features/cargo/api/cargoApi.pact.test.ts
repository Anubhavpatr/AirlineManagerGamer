// @vitest-environment node
import { MatchersV3 } from "@pact-foundation/pact";
import { describe, expect, it } from "vitest";
import { authHeaders, JSON_HEADERS, playerState, problem, PROBLEM_HEADERS, useMockServer, webPact } from "../../../shared/testing/pact/webPact";
import { CARGO_ERRORS, changeCargoService, getCargo, getCargoServices, listCargoResults, setCargoRate } from "./cargoApi";

/**
 * Consumer pact `web` -> `cargo-service` (round 13 brief C-e and the web states of C-f): the overview
 * locked, unlocked, with a pending rate, with a penalty and before the first game day; the rate and
 * its four codes; the services neutral, with a pending change and with a penalty; a service change and
 * its five codes; the results in each status, empty, and the days code. Calls the real api functions
 * of `cargoApi.ts` on the frozen provider states, one per variant the page distinguishes.
 */
const { arrayContaining, boolean, eachLike, equal, integer, regex, string } = MatchersV3;
const pact = webPact("cargo-service");

const ROUTE_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e11";
const OTHER_ROUTE_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e99";
const DATE = regex("\\d{4}-\\d{2}-\\d{2}", "2026-12-14");
const INSTANT = regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z", "2026-12-15T00:00:00Z");
/** `effectiveFrom`: a game date or an instant (the brief does not say which; the page reads both). */
const EFFECTIVE_FROM = regex("\\d{4}-\\d{2}-\\d{2}(T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z)?", "2026-12-15");

const LOCKED = "has not unlocked cargo";
const CARGO = "has cargo on route DXB-LHR";
const RATE_CHANGED = "changed the cargo rate of DXB-LHR today";
const SERVICE_CHANGED = "changed PRIORITY_RAMP today";
const SPECIALISED = "has a specialised cargo service";
const NO_GAME_DAY = "has no game day yet";

const route = {
  routeId: string(ROUTE_ID),
  from: string("DXB"),
  to: string("LHR"),
  distanceKm: integer(5492),
  demandPerDay: integer(140),
  referenceRate: integer(609),
  rate: integer(609),
  nextRate: null,
  rateChangeableAt: null,
  capacityPerDay: integer(60),
  freighters: integer(1)
};
const changedRoute = { ...route, nextRate: integer(700), rateChangeableAt: INSTANT };
const overview = (overrides: Record<string, unknown> = {}) => ({
  unlocked: equal(true),
  gameDay: DATE,
  characteristics: { TRANSIT: integer(500), COVERAGE: integer(500) },
  passengerDemandPenaltyBp: integer(0),
  routes: eachLike(route, 1),
  ...overrides
});

const neutral = {
  serviceId: string("PRIORITY_RAMP"),
  group: regex("HANDLING|COMMERCIAL", "HANDLING"),
  characteristic: regex("TRANSIT|COVERAGE", "TRANSIT"),
  pointsPerStep: integer(30),
  setting: integer(0),
  nextSetting: null,
  effectiveFrom: null,
  changeableAt: null,
  budgetUnlocked: boolean(false),
  premiumUnlocked: boolean(false),
  passengerDemandPerStepBp: integer(0)
};
const pendingRamp = { ...neutral, serviceId: equal("PRIORITY_RAMP"), nextSetting: integer(1), effectiveFrom: EFFECTIVE_FROM, changeableAt: INSTANT };
const services = (list: unknown, penaltyBp: unknown = integer(0)) => ({ services: list, points: { TRANSIT: integer(0), COVERAGE: integer(0) }, passengerDemandPenaltyBp: penaltyBp });

type Options = { body?: unknown; query?: Record<string, string> };
function call(state: string, description: string, method: string, path: string, { body, query }: Options = {}) {
  return pact
    .addInteraction()
    .given(playerState(state))
    .uponReceiving(description)
    .withRequest(method, path, (b) => {
      if (query) b.query(query);
      b.headers(authHeaders(body !== undefined));
      if (body !== undefined) b.jsonBody(body);
    });
}
function ok(state: string, description: string, method: string, path: string, response: unknown, run: () => Promise<void>, options?: Options) {
  return call(state, description, method, path, options)
    .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(response))
    .executeTest(async (server) => {
      useMockServer(server);
      await run();
    });
}
function failure(state: string, description: string, method: string, path: string, status: number, code: string, run: () => Promise<unknown>, options?: Options, cooldown = false) {
  return call(state, `${description}: ${code}`, method, path, options)
    .willRespondWith(status, (b) => b.headers(PROBLEM_HEADERS).jsonBody({ ...problem(code), ...(cooldown ? { changeableAt: INSTANT } : {}) }))
    .executeTest(async (server) => {
      useMockServer(server);
      // The page shows a cooldown's `changeableAt` from the ProblemDetail.
      const expected = cooldown ? { status, code, properties: expect.objectContaining({ changeableAt: "2026-12-15T00:00:00Z" }) } : { status, code };
      await expect(run()).rejects.toMatchObject(expected);
    });
}

const CARGO_PATH = "/api/cargo";
const SERVICES_PATH = "/api/cargo/services";
const RESULTS_PATH = "/api/cargo/results";
const ratePath = (routeId: string) => `/api/cargo/routes/${routeId}/rate`;
const servicePath = (serviceId: string) => `/api/cargo/services/${serviceId}`;

describe("web -> cargo-service: overview", () => {
  it("GET cargo: locked", () =>
    ok(LOCKED, "GET /api/cargo: locked", "GET", CARGO_PATH, overview({ unlocked: equal(false) }), async () => {
      expect(await getCargo()).toMatchObject({ unlocked: false, routes: [{ from: "DXB", to: "LHR" }] });
    }));

  it("GET cargo: unlocked, nextRate null", () =>
    ok(CARGO, "GET /api/cargo", "GET", CARGO_PATH, overview(), async () => {
      expect(await getCargo()).toEqual({
        unlocked: true,
        gameDay: "2026-12-14",
        characteristics: { TRANSIT: 500, COVERAGE: 500 },
        passengerDemandPenaltyBp: 0,
        routes: [
          {
            routeId: ROUTE_ID,
            from: "DXB",
            to: "LHR",
            distanceKm: 5492,
            demandPerDay: 140,
            referenceRate: 609,
            rate: 609,
            nextRate: null,
            rateChangeableAt: null,
            capacityPerDay: 60,
            freighters: 1
          }
        ]
      });
    }));

  it("GET cargo: a rate changed today", () =>
    ok(RATE_CHANGED, "GET /api/cargo: nextRate", "GET", CARGO_PATH, overview({ routes: eachLike(changedRoute, 1) }), async () => {
      expect((await getCargo()).routes[0]).toMatchObject({ nextRate: 700, rateChangeableAt: "2026-12-15T00:00:00Z" });
    }));

  it("GET cargo: a passenger-demand penalty", () =>
    ok(SPECIALISED, "GET /api/cargo: passengerDemandPenaltyBp", "GET", CARGO_PATH, overview({ passengerDemandPenaltyBp: equal(100) }), async () => {
      expect((await getCargo()).passengerDemandPenaltyBp).toBe(100);
    }));

  it("GET cargo: gameDay null", () => {
    // The state says nothing about the player's lock or routes, so neither is pinned.
    const { routes: _routes, ...rest } = overview({ unlocked: boolean(true), gameDay: null });
    return ok(NO_GAME_DAY, "GET /api/cargo: gameDay null", "GET", CARGO_PATH, { ...rest, routes: eachLike(route, 1) }, async () => {
      expect((await getCargo()).gameDay).toBeNull();
    });
  });
});

describe("web -> cargo-service: rates", () => {
  const description = "PUT /api/cargo/routes/{routeId}/rate";

  it("PUT rate", () =>
    ok(CARGO, description, "PUT", ratePath(ROUTE_ID), changedRoute, async () => {
      expect(await setCargoRate(ROUTE_ID, 700)).toMatchObject({ routeId: ROUTE_ID, rate: 609, nextRate: 700, rateChangeableAt: "2026-12-15T00:00:00Z" });
    }, { body: { rate: 700 } }));

  const errors = [
    { state: LOCKED, code: CARGO_ERRORS.notUnlocked, status: 409, routeId: ROUTE_ID, rate: 700 },
    { state: CARGO, code: CARGO_ERRORS.rateOutOfRange, status: 400, routeId: ROUTE_ID, rate: 100000 },
    { state: CARGO, code: CARGO_ERRORS.routeNotFound, status: 404, routeId: OTHER_ROUTE_ID, rate: 700 },
    { state: RATE_CHANGED, code: CARGO_ERRORS.rateChangeCooldown, status: 409, routeId: ROUTE_ID, rate: 650 }
  ];
  for (const e of errors) {
    it(`PUT rate: ${e.code}`, () =>
      failure(e.state, description, "PUT", ratePath(e.routeId), e.status, e.code, () => setCargoRate(e.routeId, e.rate), { body: { rate: e.rate } }, e.code === CARGO_ERRORS.rateChangeCooldown));
  }
});

describe("web -> cargo-service: services", () => {
  const description = "PUT /api/cargo/services/{serviceId}";

  it("GET services: all six at 0, nothing pending", () =>
    ok(CARGO, "GET /api/cargo/services", "GET", SERVICES_PATH, services(eachLike(neutral, 6)), async () => {
      const s = await getCargoServices();
      expect(s.services).toHaveLength(6);
      expect(s.services[0]).toEqual({
        serviceId: "PRIORITY_RAMP",
        group: "HANDLING",
        characteristic: "TRANSIT",
        pointsPerStep: 30,
        setting: 0,
        nextSetting: null,
        effectiveFrom: null,
        changeableAt: null,
        budgetUnlocked: false,
        premiumUnlocked: false,
        passengerDemandPerStepBp: 0
      });
    }));

  it("GET services: PRIORITY_RAMP changed today", () =>
    ok(SERVICE_CHANGED, "GET /api/cargo/services: nextSetting", "GET", SERVICES_PATH, services(arrayContaining(pendingRamp)), async () => {
      const ramp = (await getCargoServices()).services.find((s) => s.serviceId === "PRIORITY_RAMP");
      expect(ramp).toMatchObject({ nextSetting: 1, effectiveFrom: "2026-12-15", changeableAt: "2026-12-15T00:00:00Z" });
    }));

  it("GET services: a passenger-demand penalty", () =>
    ok(SPECIALISED, "GET /api/cargo/services: passengerDemandPenaltyBp", "GET", SERVICES_PATH,
      services(arrayContaining({ ...neutral, serviceId: regex("BONDED_WAREHOUSE|NIGHT_FREIGHTER_SLOTS", "BONDED_WAREHOUSE"), passengerDemandPerStepBp: equal(100) }), equal(100)),
      async () => {
        const s = await getCargoServices();
        expect(s.passengerDemandPenaltyBp).toBe(100);
        expect(s.services[0]).toMatchObject({ serviceId: "BONDED_WAREHOUSE", passengerDemandPerStepBp: 100 });
      }));

  it("PUT a service", () =>
    ok(CARGO, description, "PUT", servicePath("PRIORITY_RAMP"), services(arrayContaining(pendingRamp)), async () => {
      expect((await changeCargoService("PRIORITY_RAMP", 1)).services.find((s) => s.serviceId === "PRIORITY_RAMP")?.nextSetting).toBe(1);
    }, { body: { setting: 1 } }));

  const errors = [
    { state: LOCKED, code: CARGO_ERRORS.notUnlocked, status: 409, serviceId: "PRIORITY_RAMP", setting: 1 },
    { state: CARGO, code: CARGO_ERRORS.unknownService, status: 404, serviceId: "NO_SUCH_SERVICE", setting: 1 },
    { state: CARGO, code: CARGO_ERRORS.invalidSetting, status: 400, serviceId: "PRIORITY_RAMP", setting: 3 },
    { state: CARGO, code: CARGO_ERRORS.settingLocked, status: 409, serviceId: "PRIORITY_RAMP", setting: 2 },
    { state: SERVICE_CHANGED, code: CARGO_ERRORS.serviceChangeCooldown, status: 409, serviceId: "PRIORITY_RAMP", setting: -1 }
  ];
  for (const e of errors) {
    it(`PUT a service: ${e.code}`, () =>
      failure(e.state, description, "PUT", servicePath(e.serviceId), e.status, e.code, () => changeCargoService(e.serviceId, e.setting), { body: { setting: e.setting } }, e.code === CARGO_ERRORS.serviceChangeCooldown));
  }
});

describe("web -> cargo-service: results", () => {
  const days = (n: number) => ({ query: { days: String(n) } });
  const day = { gameDay: DATE, tonnes: integer(120), revenue: integer(73080), flightCosts: integer(16776), serviceCost: integer(0), net: integer(56304) };

  const variants = [
    { state: "has a settled cargo day", status: "SETTLED", net: 56304 },
    { state: "has an unpaid cargo day", status: "UNPAID", net: -16776 },
    { state: "has a cargo day being paid", status: "PENDING", net: 56304 }
  ];
  for (const v of variants) {
    it(`GET results: ${v.status}`, () =>
      ok(v.state, `GET /api/cargo/results: ${v.status}`, "GET", RESULTS_PATH, eachLike({ ...day, status: equal(v.status), net: integer(v.net) }, 1), async () => {
        expect((await listCargoResults(7))[0]).toMatchObject({ gameDay: "2026-12-14", status: v.status, net: v.net });
      }, days(7)));
  }

  it("GET results: none yet", () =>
    ok(NO_GAME_DAY, "GET /api/cargo/results: empty", "GET", RESULTS_PATH, [], async () => {
      expect(await listCargoResults(7)).toEqual([]);
    }, days(7)));

  it(`GET results: ${CARGO_ERRORS.invalidDays}`, () => failure(CARGO, "GET /api/cargo/results", "GET", RESULTS_PATH, 400, CARGO_ERRORS.invalidDays, () => listCargoResults(0), days(0)));
});
