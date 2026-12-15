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
  getOrder,
  getOrderQuote,
  getSaleQuote,
  listAircraft,
  listModels,
  placeOrder,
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
 *
 * Round 11 (brief F-c, F-d): the multiple-purchase quote, an order accepted, the order read in each
 * status value, and the order codes the page maps (`fleet.invalid_quantity`, `fleet.invalid_cabin`,
 * `fleet.model_locked`, `fleet.order_not_found`) on the frozen provider states. Fleet's provider echoes
 * any order id and prices from the request, so the examples here are ours. Round 12 (P12): `PAID`,
 * `REJECTED` and `TIMED_OUT` moved onto their own states and the order status is exact. Round 13 (U-c,
 * U-g): a freighter in the catalogue, in the list and as one aircraft (`cargoTonnes`, no seats).
 */
const { arrayContaining, boolean, eachLike, equal, integer, number, regex, string } = MatchersV3;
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

describe("web -> fleet-service: multiple-aircraft orders (round 11)", () => {
  const ORDER_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e66";
  const AIRCRAFT_IDS = ["0193b2a4-7c1e-5d55-9f0e-2a0d6c3b9e01"];
  const CATALOGUE = "sees the catalogue";
  const LOCKED = "sees a model locked by research";
  const CANNOT = "cannot order some aircraft";
  const BEING_PAID = "has an order being paid";
  const COMPLETED = "has a completed order";

  // KS-40 at 1,200,000 cash, 3 aircraft, base cap 600 bp: 300 bp, 1,164,000 each, 3,492,000 in all.
  const quoteBody = { modelId: string("KS-40"), quantity: integer(3), listPrice: integer(1200000), discountBp: integer(300), unitPrice: integer(1164000), total: integer(3492000), capBp: integer(600) };
  const orderBody = (status: string, created: number, aircraftIds: unknown) => ({
    orderId: string(ORDER_ID),
    modelId: string("KS-40"),
    quantity: integer(3),
    unitPrice: integer(1164000),
    discountBp: integer(300),
    total: integer(3492000),
    // Round 12 (P12): one provider state per status, so the status is exact (no regex).
    status,
    created: integer(created),
    aircraftIds
  });
  const quoteQuery = (quantity: number, modelId = "KS-40") => ({ query: { modelId, quantity: String(quantity) } });

  it("GET orders/quote", () =>
    ok(CATALOGUE, "GET /api/fleet/orders/quote", "GET", "/api/fleet/orders/quote", 200, quoteBody, async () => {
      expect(await getOrderQuote("KS-40", 3)).toEqual({ modelId: "KS-40", quantity: 3, listPrice: 1200000, discountBp: 300, unitPrice: 1164000, total: 3492000, capBp: 600 });
    }, quoteQuery(3)));

  it(`GET orders/quote: ${FLEET_ERRORS.invalidQuantity}`, () =>
    failure(CANNOT, "GET /api/fleet/orders/quote", "GET", "/api/fleet/orders/quote", 400, FLEET_ERRORS.invalidQuantity, () => getOrderQuote("KS-40", 11), quoteQuery(11)));

  it(`GET orders/quote: ${FLEET_ERRORS.modelLocked}`, () =>
    failure(LOCKED, "GET /api/fleet/orders/quote", "GET", "/api/fleet/orders/quote", 409, FLEET_ERRORS.modelLocked, () => getOrderQuote("NS-260", 3), quoteQuery(3, "NS-260")));

  const request = { modelId: "KS-40", economy: 30, business: 6, first: 0, quantity: 3 };
  it("POST orders", () =>
    ok(CATALOGUE, "POST /api/fleet/orders", "POST", "/api/fleet/orders", 202, orderBody("PAYMENT_PENDING", 0, []), async () => {
      expect(await placeOrder(request)).toEqual({
        orderId: ORDER_ID,
        modelId: "KS-40",
        quantity: 3,
        unitPrice: 1164000,
        discountBp: 300,
        total: 3492000,
        status: "PAYMENT_PENDING",
        created: 0,
        aircraftIds: []
      });
    }, { body: request }));

  const placeErrors = [
    { state: CANNOT, code: FLEET_ERRORS.invalidQuantity, status: 400, body: { ...request, quantity: 11 } },
    { state: CANNOT, code: FLEET_ERRORS.invalidCabin, status: 400, body: { ...request, economy: 300 } },
    { state: LOCKED, code: FLEET_ERRORS.modelLocked, status: 409, body: { ...request, modelId: "NS-260" } }
  ];
  for (const e of placeErrors) {
    it(`POST orders: ${e.code}`, () =>
      failure(e.state, "POST /api/fleet/orders", "POST", "/api/fleet/orders", e.status, e.code, () => placeOrder(e.body), { body: e.body }));
  }

  const orderPath = `/api/fleet/orders/${ORDER_ID}`;
  it("GET orders/{id}: PAYMENT_PENDING", () =>
    ok(BEING_PAID, "GET /api/fleet/orders/{orderId}: PAYMENT_PENDING", "GET", orderPath, 200, orderBody("PAYMENT_PENDING", 0, []), async () => {
      expect(await getOrder(ORDER_ID)).toMatchObject({ status: "PAYMENT_PENDING", created: 0, aircraftIds: [] });
    }));

  // Round 12 (brief M-e, P12): PAID, REJECTED and TIMED_OUT each have their own provider state.
  const statusStates = [
    { status: "PAID", state: "has a paid order" },
    { status: "REJECTED", state: "has a rejected order" },
    { status: "TIMED_OUT", state: "has a timed-out order" }
  ];
  for (const { status, state } of statusStates) {
    it(`GET orders/{id}: ${status}`, () =>
      ok(state, `GET /api/fleet/orders/{orderId}: ${status}`, "GET", orderPath, 200, orderBody(status, 0, []), async () => {
        expect((await getOrder(ORDER_ID)).status).toBe(status);
      }));
  }

  it("GET orders/{id}: COMPLETED", () =>
    ok(COMPLETED, "GET /api/fleet/orders/{orderId}: COMPLETED", "GET", orderPath, 200, orderBody("COMPLETED", 3, eachLike(string(AIRCRAFT_IDS[0]), 1)), async () => {
      expect(await getOrder(ORDER_ID)).toMatchObject({ status: "COMPLETED", created: 3, aircraftIds: AIRCRAFT_IDS });
    }));

  it(`GET orders/{id}: ${FLEET_ERRORS.orderNotFound}`, () => {
    const missing = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e99";
    return failure(CATALOGUE, "GET /api/fleet/orders/{orderId}", "GET", `/api/fleet/orders/${missing}`, 404, FLEET_ERRORS.orderNotFound, () => getOrder(missing));
  });
});

describe("web -> fleet-service: freighters (round 13)", () => {
  const IN_SERVICE = "has a freighter in service on route DXB-LHR";
  const freighter = {
    ...inService,
    modelId: string("AF-60"),
    modelName: string("Aerolis Hauler 60"),
    economy: equal(0),
    business: equal(0),
    first: equal(0),
    assignment: { routeId: string(ROUTE_ID), weeklyRotations: integer(7) },
    pendingCheck: null,
    cargoTonnes: integer(60)
  };

  it("GET models: a freighter", () =>
    ok("sees a freighter in the catalogue", "GET /api/fleet/models: freighter", "GET", "/api/fleet/models", 200,
      arrayContaining({
        ...model,
        modelId: equal("KF-20"),
        name: string("Kestrel 20F"),
        cabinUnits: equal(0),
        maxBusiness: equal(0),
        maxFirst: equal(0),
        locked: boolean(true),
        unlockResearchId: string("CRG-KF-20"),
        cargoTonnes: equal(20)
      }),
      async () => {
        expect((await listModels()).find((m) => m.modelId === "KF-20")).toMatchObject({ cabinUnits: 0, cargoTonnes: 20, unlockResearchId: "CRG-KF-20" });
      }));

  it("GET aircraft: a freighter", () =>
    ok(IN_SERVICE, "GET /api/fleet/aircraft: freighter", "GET", "/api/fleet/aircraft", 200, eachLike(freighter, 1), async () => {
      expect((await listAircraft())[0]).toMatchObject({ cargoTonnes: 60, economy: 0, business: 0, first: 0 });
    }));

  it("GET aircraft/{id}: a freighter", () =>
    ok(IN_SERVICE, "GET /api/fleet/aircraft/{aircraftId}: freighter", "GET", aircraftPath, 200, freighter, async () => {
      expect(await getAircraft(AIRCRAFT_ID)).toMatchObject({ cargoTonnes: 60, economy: 0, assignment: { weeklyRotations: 7 } });
    }));
});
