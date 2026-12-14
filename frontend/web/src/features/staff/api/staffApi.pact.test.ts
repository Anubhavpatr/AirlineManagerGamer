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
import { getHiring, getStaff, getTraining, hireStaff, retireStaff, STAFF_ERRORS, TrainingArea, TrainingStep, trainStaff } from "./staffApi";

/**
 * Consumer pact `web` -> `staff-service` (ADR 0034, round 10 Part 2): the staff body (with and
 * without `pendingHiring`), hiring and its status, retirement, and each `staff.*` error code of the
 * brief (READY-staff-api.md). Calls the real api functions of `staffApi.ts` (feature/staff-ui), so the
 * requests are the ones the page sends and the answers go through the page's zod schemas. The round 10
 * integrator replaced the Pact agent's local request helpers with them; the interactions are unchanged.
 * Round 12 (brief T-g, T-h): the read model's `levels`, `training` (with `pending` null and non-null)
 * and `managers`, `POST /api/staff/training` with its five codes, and the training read in each status,
 * one frozen provider state per variant.
 */
const { integer, regex, string } = MatchersV3;
const pact = webPact("staff-service");

const REQUEST_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9ecc";
const HIRING_STATUS = (s: string) => regex("PAYMENT_PENDING|HIRED|REJECTED|TIMED_OUT", s);

const staff = (pendingHiring: unknown) => ({
  jobs: integer(37),
  agencyWorkers: integer(27),
  permanentWorkers: integer(10),
  idleWorkers: integer(0),
  dailyPayroll: integer(3840),
  wages: { agencyPerDay: integer(120), permanentPerDay: integer(60), hiringCost: integer(300) },
  byAsset: { hubs: integer(25), routes: integer(6), aircraft: integer(6) },
  pendingHiring
});
const hiring = (status: string) => ({ requestId: string(REQUEST_ID), workers: integer(10), cost: integer(3000), status: HIRING_STATUS(status) });

const STAFFED = "has staff for its hub, route and aircraft";
const PENDING = "has a hiring waiting for the wallet";

function call(state: string, description: string, method: string, path: string, body?: unknown) {
  return pact
    .addInteraction()
    .given(playerState(state))
    .uponReceiving(description)
    .withRequest(method, path, (b) => {
      b.headers(authHeaders(body !== undefined));
      if (body !== undefined) b.jsonBody(body);
    });
}

function failure(state: string, description: string, method: string, path: string, status: number, code: string, run: () => Promise<unknown>, body?: unknown) {
  return call(state, `${description}: ${code}`, method, path, body)
    .willRespondWith(status, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(code)))
    .executeTest(async (server) => {
      useMockServer(server);
      await expect(run()).rejects.toMatchObject({ status, code });
    });
}

describe("web -> staff-service", () => {
  it("GET staff", () =>
    call(PENDING, "GET /api/staff", "GET", "/api/staff")
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(staff({ requestId: string(REQUEST_ID), workers: integer(10), cost: integer(3000) })))
      .executeTest(async (server) => {
        useMockServer(server);
        const s = await getStaff();
        expect(s).toMatchObject({ jobs: 37, byAsset: { hubs: 25 }, pendingHiring: { requestId: REQUEST_ID, workers: 10, cost: 3000 } });
      }));

  it("GET staff: pendingHiring null", () =>
    call(STAFFED, "GET /api/staff: pendingHiring null", "GET", "/api/staff")
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(staff(null)))
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await getStaff()).pendingHiring).toBeNull();
      }));

  it("POST hiring", () =>
    call(STAFFED, "POST /api/staff/hiring", "POST", "/api/staff/hiring", { workers: 10 })
      .willRespondWith(202, (b) => b.headers(JSON_HEADERS).jsonBody(hiring("PAYMENT_PENDING")))
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await hireStaff(10)).toEqual({ requestId: REQUEST_ID, workers: 10, cost: 3000, status: "PAYMENT_PENDING" });
      }));

  const hiringErrors = [
    { code: "staff.invalid_workers", status: 400, workers: 0, state: STAFFED },
    { code: "staff.not_enough_agency_workers", status: 409, workers: 500, state: STAFFED },
    { code: "staff.hiring_pending", status: 409, workers: 5, state: PENDING }
  ];
  for (const e of hiringErrors) {
    it(`POST hiring: ${e.code}`, () =>
      failure(e.state, "POST /api/staff/hiring", "POST", "/api/staff/hiring", e.status, e.code, () => hireStaff(e.workers), { workers: e.workers }));
  }

  it("GET hiring", () =>
    call(STAFFED, "GET /api/staff/hiring/{requestId}", "GET", `/api/staff/hiring/${REQUEST_ID}`)
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(hiring("HIRED")))
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await getHiring(REQUEST_ID)).status).toBe("HIRED");
      }));

  it("GET hiring: staff.hiring_not_found", () => {
    const other = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9edd";
    return failure(STAFFED, "GET /api/staff/hiring/{requestId}", "GET", `/api/staff/hiring/${other}`, 404, "staff.hiring_not_found", () => getHiring(other));
  });

  it("POST retirement", () =>
    call(STAFFED, "POST /api/staff/retirement", "POST", "/api/staff/retirement", { workers: 2 })
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(staff(null)))
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await retireStaff(2)).permanentWorkers).toBe(10);
      }));

  const retirementErrors = [
    { code: "staff.invalid_workers", status: 400, workers: 0 },
    { code: "staff.not_enough_idle_workers", status: 409, workers: 3 }
  ];
  for (const e of retirementErrors) {
    it(`POST retirement: ${e.code}`, () =>
      failure(STAFFED, "POST /api/staff/retirement", "POST", "/api/staff/retirement", e.status, e.code, () => retireStaff(e.workers), { workers: e.workers }));
  }
});

describe("web -> staff-service: training and managers (round 12)", () => {
  const TRAINING_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9ed1";
  const UNTRAINED = "has untrained staff";
  const BEING_PAID = "has a training being paid";
  const TRAINED = "has trained staff and a manager";

  const AREAS: ReadonlyArray<[TrainingArea, [string, string, string]]> = [
    ["GROUND", ["RELIABILITY", "SAFETY", "VALUE_FOR_MONEY"]],
    ["CABIN", ["COMFORT", "ONBOARD_EXPERIENCE", "SAFETY"]],
    ["COMMERCIAL", ["EXTRAS", "VALUE_FOR_MONEY", "COMFORT"]],
    ["TECHNICAL", ["SAFETY", "RELIABILITY", "ONBOARD_EXPERIENCE"]]
  ];
  const perArea = (ground: number) => ({ GROUND: integer(ground), CABIN: integer(0), COMMERCIAL: integer(0), TECHNICAL: integer(0) });
  /** The four areas in T-b order; GROUND with `entry` and `professional`, the gauges A, B, C as T-d fills them. */
  const areas = (entry: number, professional: number) =>
    AREAS.map(([area, characteristics]) => {
      const e = area === "GROUND" ? entry : 0;
      const p = area === "GROUND" ? professional : 0;
      const units = [e + p, p, Math.floor(p / 2)];
      return {
        area,
        characteristics,
        entry: integer(e),
        professional: integer(p),
        gauges: characteristics.map((characteristic, i) => ({ characteristic, units: integer(units[i]!), size: integer(40), points: integer(0) }))
      };
    });
  const points = { VALUE_FOR_MONEY: integer(0), COMFORT: integer(0), RELIABILITY: integer(0), ONBOARD_EXPERIENCE: integer(0), EXTRAS: integer(0), SAFETY: integer(0) };
  const wages = {
    agencyPerDay: integer(120),
    permanentPerDay: integer(60),
    hiringCost: integer(300),
    entryPerDay: integer(70),
    professionalPerDay: integer(85),
    managerPerDay: integer(160),
    trainingCost: { ENTRY: integer(400), PROFESSIONAL: integer(900), MANAGER: integer(2500) }
  };
  const training = (status: string, trained: unknown, step: TrainingStep = "ENTRY", workers = 10, cost = 4000) => ({
    requestId: string(TRAINING_ID),
    area: "GROUND",
    step,
    workers: integer(workers),
    cost: integer(cost),
    status,
    trained
  });
  /** The round 10 counts plus the round 12 blocks; `pendingHiring` and `byAsset` are not read by these interactions. */
  const staffBody = (o: { recruits: number; entry: number; professional: number; managers: number; pending: unknown; managersBlock: Record<string, unknown> }) => ({
    jobs: integer(10),
    agencyWorkers: integer(0),
    permanentWorkers: integer(10),
    idleWorkers: integer(0),
    dailyPayroll: integer(o.managers > 0 ? 751 : 600),
    wages,
    levels: { recruits: integer(o.recruits), entry: perArea(o.entry), professional: perArea(o.professional), managers: integer(o.managers) },
    training: { areas: areas(o.entry, o.professional), points, pending: o.pending },
    managers: o.managersBlock
  });
  const noManagers = { managers: integer(0), coverPerManager: integer(40), covered: integer(0), savingPerDay: integer(0), overRatio: false, surchargePerDay: integer(0) };

  it("GET staff: untrained, training.pending null", () =>
    call(UNTRAINED, "GET /api/staff: untrained staff", "GET", "/api/staff")
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(staffBody({ recruits: 10, entry: 0, professional: 0, managers: 0, pending: null, managersBlock: noManagers })))
      .executeTest(async (server) => {
        useMockServer(server);
        const s = await getStaff();
        expect(s.levels).toEqual({ recruits: 10, entry: { GROUND: 0, CABIN: 0, COMMERCIAL: 0, TECHNICAL: 0 }, professional: { GROUND: 0, CABIN: 0, COMMERCIAL: 0, TECHNICAL: 0 }, managers: 0 });
        expect(s.training?.areas.map((a) => a.area)).toEqual(["GROUND", "CABIN", "COMMERCIAL", "TECHNICAL"]);
        expect(s.training?.areas[0]?.gauges[0]).toEqual({ characteristic: "RELIABILITY", units: 0, size: 40, points: 0 });
        expect(s.training?.pending).toBeNull();
        expect(s.wages?.trainingCost).toEqual({ ENTRY: 400, PROFESSIONAL: 900, MANAGER: 2500 });
        expect(s.managers).toMatchObject({ managers: 0, coverPerManager: 40, overRatio: false });
      }));

  it("GET staff: a training being paid (training.pending)", () =>
    call(BEING_PAID, "GET /api/staff: training.pending", "GET", "/api/staff")
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody(staffBody({ recruits: 10, entry: 0, professional: 0, managers: 0, pending: training("PAYMENT_PENDING", null), managersBlock: noManagers }))
      )
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await getStaff()).training?.pending).toEqual({ requestId: TRAINING_ID, area: "GROUND", step: "ENTRY", workers: 10, cost: 4000, status: "PAYMENT_PENDING", trained: null });
      }));

  it("GET staff: trained staff and a manager (gauges, points, managers)", () =>
    call(TRAINED, "GET /api/staff: trained staff and a manager", "GET", "/api/staff")
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody(
          staffBody({
            recruits: 0,
            entry: 8,
            professional: 1,
            managers: 1,
            pending: null,
            managersBlock: { managers: integer(1), coverPerManager: integer(40), covered: integer(9), savingPerDay: integer(54), overRatio: false, surchargePerDay: integer(0) }
          })
        )
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const s = await getStaff();
        expect(s.levels?.entry.GROUND).toBe(8);
        expect(s.training?.areas[0]).toMatchObject({ area: "GROUND", entry: 8, professional: 1 });
        expect(s.training?.areas[0]?.gauges.map((g) => g.units)).toEqual([9, 1, 0]);
        expect(s.training?.points.SAFETY).toBe(0);
        expect(s.managers).toEqual({ managers: 1, coverPerManager: 40, covered: 9, savingPerDay: 54, overRatio: false, surchargePerDay: 0 });
      }));

  const request = { area: "GROUND" as const, step: "ENTRY" as const, workers: 10 };
  it("POST training", () =>
    call(UNTRAINED, "POST /api/staff/training", "POST", "/api/staff/training", request)
      .willRespondWith(202, (b) => b.headers(JSON_HEADERS).jsonBody(training("PAYMENT_PENDING", null)))
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await trainStaff(request)).toEqual({ requestId: TRAINING_ID, area: "GROUND", step: "ENTRY", workers: 10, cost: 4000, status: "PAYMENT_PENDING", trained: null });
      }));

  const trainingErrors = [
    { state: UNTRAINED, code: STAFF_ERRORS.invalidArea, status: 400, body: { area: "NOWHERE", step: "ENTRY", workers: 1 } },
    { state: UNTRAINED, code: STAFF_ERRORS.invalidTrainingStep, status: 400, body: { area: "GROUND", step: "CAPTAIN", workers: 1 } },
    { state: UNTRAINED, code: STAFF_ERRORS.invalidWorkers, status: 400, body: { area: "GROUND", step: "ENTRY", workers: 0 } },
    { state: UNTRAINED, code: STAFF_ERRORS.notEnoughTrainableWorkers, status: 409, body: { area: "GROUND", step: "ENTRY", workers: 1000 } },
    { state: BEING_PAID, code: STAFF_ERRORS.trainingPending, status: 409, body: { area: "GROUND", step: "ENTRY", workers: 5 } }
  ];
  for (const e of trainingErrors) {
    it(`POST training: ${e.code}`, () =>
      // The api function is typed to the frozen areas and steps; the invalid ones are what a stale or tampered client would send.
      failure(e.state, "POST /api/staff/training", "POST", "/api/staff/training", e.status, e.code, () => trainStaff(e.body as Parameters<typeof trainStaff>[0]), e.body));
  }

  const trainingPath = `/api/staff/training/${TRAINING_ID}`;
  const reads = [
    { state: BEING_PAID, status: "PAYMENT_PENDING", trained: null, expected: null },
    { state: TRAINED, status: "TRAINED", trained: integer(1), expected: 1 },
    { state: "has a rejected training", status: "REJECTED", trained: null, expected: null },
    { state: "has a timed-out training", status: "TIMED_OUT", trained: null, expected: null }
  ];
  for (const r of reads) {
    it(`GET training: ${r.status}`, () => {
      const body = r.status === "TRAINED" ? training(r.status, r.trained, "MANAGER", 1, 2500) : training(r.status, r.trained);
      return call(r.state, `GET /api/staff/training/{requestId}: ${r.status}`, "GET", trainingPath)
        .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(body))
        .executeTest(async (server) => {
          useMockServer(server);
          expect(await getTraining(TRAINING_ID)).toMatchObject({ requestId: TRAINING_ID, status: r.status, trained: r.expected });
        });
    });
  }

  it("GET training: staff.training_not_found", () => {
    const other = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9ed9";
    return failure(UNTRAINED, "GET /api/staff/training/{requestId}", "GET", `/api/staff/training/${other}`, 404, STAFF_ERRORS.trainingNotFound, () => getTraining(other));
  });
});
