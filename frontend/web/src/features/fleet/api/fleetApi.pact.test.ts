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
  assignAircraft,
  buyAircraft,
  FLEET_ERRORS,
  getAircraft,
  getSaleQuote,
  listAircraft,
  listModels,
  reconfigureCabin,
  requestCheck,
  sellAircraft,
  setSchedule,
  unassignAircraft
} from "./fleetApi";

/**
 * Consumer pact `web` -> `fleet-service` (ADR 0034): the catalogue (plain, for a route, a locked
 * model), ordering, the fleet list and one aircraft (in service and assigned; in delivery:
 * `assignment` null; cancelled: `cancelReason` set), cabin, assignment, schedule, checks and the
 * sale. Each of the sixteen error codes the fleet messages map is one interaction, on the endpoint
 * that answers it.
 */
const { boolean, eachLike, integer, number, regex, string } = MatchersV3;
const pact = webPact("fleet-service");

const AIRCRAFT_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e88";
const ROUTE_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e11";
const REQUEST_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e55";
const INSTANT = regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z", "2026-12-11T10:00:00Z");
const STATUS = (s: string) => regex("PENDING_PAYMENT|IN_DELIVERY|IN_SERVICE|CANCELLED|SOLD", s);
const CHECK = (s: string) => regex("A|D", s);

const model = {
  modelId: string("KS-40"),
  name: string("Kestrel 40"),
  maker: string("Kestrel"),
  rangeKm: integer(1500),
  cruiseKmh: integer(480),
  category: integer(2),
  cabinUnits: integer(48),
  maxBusiness: integer(8),
  maxFirst: integer(0),
  price: integer(1200000),
  checkACost: integer(12000),
  checkDCost: integer(90000),
  fits: null,
  maxWeeklyRotations: null,
  locked: boolean(false),
  unlockResearchId: null
};
const inService = {
  aircraftId: string(AIRCRAFT_ID),
  modelId: string("KS-40"),
  modelName: string("Kestrel 40"),
  registration: string("AM-7Q2K"),
  status: STATUS("IN_SERVICE"),
  economy: integer(30),
  business: integer(6),
  first: integer(0),
  wearPercent: integer(16),
  ageBand: integer(2),
  assignment: { routeId: string(ROUTE_ID), weeklyRotations: integer(49) },
  pendingCheck: CHECK("A"),
  price: integer(1200000),
  orderedAt: INSTANT,
  deliveredAt: INSTANT,
  cancelReason: null,
  deliveryDueAt: null,
  departures: eachLike(integer(204), 1),
  roundTripMinutes: integer(204),
  utilisation: number(0.9916)
};

type Options = { body?: unknown; query?: Record<string, string> };
function call(state: string, description: string, method: string, path: string, options: Options = {}) {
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

function ok(state: string, description: string, method: string, path: string, status: number, body: unknown, run: () => Promise<void>, options: Options = {}) {
  return call(state, description, method, path, options)
    .willRespondWith(status, (b) => b.headers(JSON_HEADERS).jsonBody(body))
    .executeTest(async (server) => {
      useMockServer(server);
      await run();
    });
}

function failure(state: string, description: string, method: string, path: string, status: number, code: string, run: () => Promise<unknown>, options: Options = {}) {
  return call(state, `${description}: ${code}`, method, path, options)
    .willRespondWith(status, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(code)))
    .executeTest(async (server) => {
      useMockServer(server);
      await expect(run()).rejects.toMatchObject({ status, code });
    });
}

const aircraftPath = `/api/fleet/aircraft/${AIRCRAFT_ID}`;
const FLEET = "has an aircraft in service on route DXB-LHR";

describe("web -> fleet-service: catalogue and orders", () => {
  it("GET models: fits null", () =>
    ok("sees the catalogue", "GET /api/fleet/models: fits null", "GET", "/api/fleet/models", 200, eachLike(model, 1), async () => {
      const [m] = await listModels();
      expect(m).toMatchObject({ modelId: "KS-40", fits: null, maxWeeklyRotations: null, locked: false, unlockResearchId: null });
    }));

  it("GET models for a route", () =>
    ok("sees the catalogue", "GET /api/fleet/models?routeId=", "GET", "/api/fleet/models", 200,
      eachLike({ ...model, fits: boolean(true), maxWeeklyRotations: integer(11) }, 1),
      async () => {
        expect((await listModels(ROUTE_ID))[0]).toMatchObject({ fits: true, maxWeeklyRotations: 11 });
      },
      { query: { routeId: ROUTE_ID } }));

  it("GET models: locked", () =>
    ok("sees a model locked by research", "GET /api/fleet/models: locked", "GET", "/api/fleet/models", 200,
      eachLike({ ...model, modelId: string("NS-260"), locked: boolean(true), unlockResearchId: string("AIR-NS-260") }, 1),
      async () => {
        expect((await listModels())[0]).toMatchObject({ locked: true, unlockResearchId: "AIR-NS-260" });
      }));

  const order = { modelId: "KS-40", economy: 30, business: 6, first: 0 };
  it("POST aircraft", () =>
    ok("sees the catalogue", "POST /api/fleet/aircraft", "POST", "/api/fleet/aircraft", 202,
      { aircraftId: string(AIRCRAFT_ID), status: STATUS("PENDING_PAYMENT"), price: integer(1200000) },
      async () => {
        expect(await buyAircraft(order)).toEqual({ aircraftId: AIRCRAFT_ID, status: "PENDING_PAYMENT", price: 1200000 });
      },
      { body: order }));

  const orderErrors = [
    { code: FLEET_ERRORS.modelNotFound, status: 404, body: { ...order, modelId: "XX-99" } },
    { code: FLEET_ERRORS.invalidCabin, status: 400, body: { ...order, economy: 300 } },
    { code: FLEET_ERRORS.modelLocked, status: 409, body: { ...order, modelId: "NS-260" } }
  ];
  for (const e of orderErrors) {
    it(`POST aircraft: ${e.code}`, () =>
      failure("cannot order some aircraft", "POST /api/fleet/aircraft", "POST", "/api/fleet/aircraft", e.status, e.code, () => buyAircraft(e.body), { body: e.body }));
  }
});

describe("web -> fleet-service: the fleet", () => {
  it("GET aircraft", () =>
    ok(FLEET, "GET /api/fleet/aircraft", "GET", "/api/fleet/aircraft", 200, eachLike(inService, 1), async () => {
      const [a] = await listAircraft();
      expect(a).toMatchObject({ status: "IN_SERVICE", assignment: { routeId: ROUTE_ID, weeklyRotations: 49 }, pendingCheck: "A", utilisation: 0.9916 });
    }));

  it("GET aircraft/{id}", () =>
    ok(FLEET, "GET /api/fleet/aircraft/{aircraftId}", "GET", aircraftPath, 200, inService, async () => {
      expect((await getAircraft(AIRCRAFT_ID)).departures).toEqual([204]);
    }));

  it("GET aircraft/{id}: assignment null", () =>
    ok("has an aircraft in delivery", "GET /api/fleet/aircraft/{aircraftId}: assignment null", "GET", aircraftPath, 200,
      {
        ...inService,
        status: STATUS("IN_DELIVERY"),
        wearPercent: integer(0),
        ageBand: integer(1),
        assignment: null,
        pendingCheck: null,
        deliveredAt: null,
        deliveryDueAt: INSTANT,
        departures: [],
        roundTripMinutes: null,
        utilisation: number(0)
      },
      async () => {
        const a = await getAircraft(AIRCRAFT_ID);
        expect(a).toMatchObject({ status: "IN_DELIVERY", assignment: null, pendingCheck: null, deliveredAt: null, deliveryDueAt: "2026-12-11T10:00:00Z", roundTripMinutes: null });
      }));

  it("GET aircraft/{id}: cancelReason", () =>
    ok("has a cancelled order", "GET /api/fleet/aircraft/{aircraftId}: cancelReason", "GET", aircraftPath, 200,
      {
        ...inService,
        status: STATUS("CANCELLED"),
        wearPercent: integer(0),
        ageBand: integer(1),
        assignment: null,
        pendingCheck: null,
        deliveredAt: null,
        cancelReason: string("wallet.insufficient_funds"),
        departures: [],
        roundTripMinutes: null,
        utilisation: number(0)
      },
      async () => {
        expect((await getAircraft(AIRCRAFT_ID)).cancelReason).toBe("wallet.insufficient_funds");
      }));

  it("GET aircraft/{id}: fleet.aircraft_not_found", () => {
    const missing = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e97";
    return failure(FLEET, "GET /api/fleet/aircraft/{aircraftId}", "GET", `/api/fleet/aircraft/${missing}`, 404, FLEET_ERRORS.aircraftNotFound, () => getAircraft(missing));
  });
});

describe("web -> fleet-service: cabin, assignment, schedule", () => {
  const cabin = { economy: 30, business: 6, first: 0 };
  it("PUT cabin", () =>
    ok(FLEET, "PUT /api/fleet/aircraft/{aircraftId}/cabin", "PUT", `${aircraftPath}/cabin`, 200, inService, async () => {
      expect((await reconfigureCabin(AIRCRAFT_ID, cabin)).economy).toBe(30);
    }, { body: cabin }));

  const cabinErrors = [
    { code: FLEET_ERRORS.invalidCabin, status: 400, body: { economy: 300, business: 6, first: 0 } },
    { code: FLEET_ERRORS.aircraftNotInService, status: 409, body: { economy: 20, business: 6, first: 0 } },
    { code: FLEET_ERRORS.paymentPending, status: 409, body: { economy: 10, business: 6, first: 0 } }
  ];
  for (const e of cabinErrors) {
    it(`PUT cabin: ${e.code}`, () =>
      failure("cannot change some things on its aircraft", "PUT /api/fleet/aircraft/{aircraftId}/cabin", "PUT", `${aircraftPath}/cabin`, e.status, e.code, () => reconfigureCabin(AIRCRAFT_ID, e.body), { body: e.body }));
  }

  const assignment = { routeId: ROUTE_ID, weeklyRotations: 49 };
  it("PUT assignment", () =>
    ok(FLEET, "PUT /api/fleet/aircraft/{aircraftId}/assignment", "PUT", `${aircraftPath}/assignment`, 200, inService, async () => {
      expect((await assignAircraft(AIRCRAFT_ID, assignment)).assignment).toEqual(assignment);
    }, { body: assignment }));

  const assignErrors = [
    { code: FLEET_ERRORS.outOfRange, rotations: 1 },
    { code: FLEET_ERRORS.runwayTooShort, rotations: 2 },
    { code: FLEET_ERRORS.weeklyHoursExceeded, rotations: 99 },
    { code: FLEET_ERRORS.routeNotActive, rotations: 3 },
    { code: FLEET_ERRORS.aircraftWornOut, rotations: 4 }
  ];
  for (const e of assignErrors) {
    it(`PUT assignment: ${e.code}`, () => {
      const body = { routeId: ROUTE_ID, weeklyRotations: e.rotations };
      return failure("cannot change some things on its aircraft", "PUT /api/fleet/aircraft/{aircraftId}/assignment", "PUT", `${aircraftPath}/assignment`, 409, e.code, () => assignAircraft(AIRCRAFT_ID, body), { body });
    });
  }

  it("DELETE assignment", () =>
    call(FLEET, "DELETE /api/fleet/aircraft/{aircraftId}/assignment", "DELETE", `${aircraftPath}/assignment`)
      .willRespondWith(204)
      .executeTest(async (server) => {
        useMockServer(server);
        await expect(unassignAircraft(AIRCRAFT_ID)).resolves.toBeUndefined();
      }));

  const schedule = { routeId: ROUTE_ID, departures: [0, 204] };
  it("PUT schedule", () =>
    ok(FLEET, "PUT /api/fleet/aircraft/{aircraftId}/schedule", "PUT", `${aircraftPath}/schedule`, 200, inService, async () => {
      expect((await setSchedule(AIRCRAFT_ID, schedule)).roundTripMinutes).toBe(204);
    }, { body: schedule }));

  const scheduleErrors = [
    { code: FLEET_ERRORS.scheduleOverlap, status: 409, departures: [0, 100] },
    { code: FLEET_ERRORS.invalidSchedule, status: 400, departures: [] as number[] }
  ];
  for (const e of scheduleErrors) {
    it(`PUT schedule: ${e.code}`, () => {
      const body = { routeId: ROUTE_ID, departures: e.departures };
      return failure("cannot change some things on its aircraft", "PUT /api/fleet/aircraft/{aircraftId}/schedule", "PUT", `${aircraftPath}/schedule`, e.status, e.code, () => setSchedule(AIRCRAFT_ID, body), { body });
    });
  }
});

describe("web -> fleet-service: checks and sale", () => {
  it("POST checks", () =>
    ok(FLEET, "POST /api/fleet/aircraft/{aircraftId}/checks", "POST", `${aircraftPath}/checks`, 202,
      { aircraftId: string(AIRCRAFT_ID), check: CHECK("A"), cost: integer(12000) },
      async () => {
        expect(await requestCheck(AIRCRAFT_ID, "A")).toEqual({ aircraftId: AIRCRAFT_ID, check: "A", cost: 12000 });
      },
      { body: { type: "A" } }));

  it("POST checks: fleet.check_not_needed", () =>
    failure("cannot change some things on its aircraft", "POST /api/fleet/aircraft/{aircraftId}/checks", "POST", `${aircraftPath}/checks`, 409, FLEET_ERRORS.checkNotNeeded, () => requestCheck(AIRCRAFT_ID, "D"), { body: { type: "D" } }));

  it("GET sale quote", () =>
    ok(FLEET, "GET /api/fleet/aircraft/{aircraftId}/sale-quote", "GET", `${aircraftPath}/sale-quote`, 200,
      { value: integer(840000), partsValue: integer(120000), ageBand: integer(2), wear: integer(16) },
      async () => {
        expect(await getSaleQuote(AIRCRAFT_ID)).toEqual({ value: 840000, partsValue: 120000, ageBand: 2, wear: 16 });
      }));

  it("POST sale", () =>
    ok(FLEET, "POST /api/fleet/aircraft/{aircraftId}/sale", "POST", `${aircraftPath}/sale`, 202,
      { aircraftId: string(AIRCRAFT_ID), value: integer(840000), requestId: string(REQUEST_ID) },
      async () => {
        expect(await sellAircraft(AIRCRAFT_ID, 840000)).toEqual({ aircraftId: AIRCRAFT_ID, value: 840000, requestId: REQUEST_ID });
      },
      { body: { minValue: 840000 } }));

  const saleErrors = [
    { code: FLEET_ERRORS.aircraftAssigned, minValue: 1 },
    { code: FLEET_ERRORS.saleValueChanged, minValue: 900000 }
  ];
  for (const e of saleErrors) {
    it(`POST sale: ${e.code}`, () =>
      failure("cannot change some things on its aircraft", "POST /api/fleet/aircraft/{aircraftId}/sale", "POST", `${aircraftPath}/sale`, 409, e.code, () => sellAircraft(AIRCRAFT_ID, e.minValue), { body: { minValue: e.minValue } }));
  }
});
