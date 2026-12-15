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
import { getHiring, getStaff, getTraining, hireStaff, retireStaff, STAFF_ERRORS, TrainingArea, trainStaff } from "./staffApi";

/**
 * Consumer pact `web` -> `staff-service` (ADR 0034, round 10 Part 2): the staff body (with and
 * without `pendingHiring`), hiring and its status, retirement, and each `staff.*` error code of the
 * brief (READY-staff-api.md). Calls the real api functions of `staffApi.ts` (feature/staff-ui), so the
 * requests are the ones the page sends and the answers go through the page's zod schemas. The round 10
 * integrator replaced the Pact agent's local request helpers with them; the interactions are unchanged.
 * Round 12 (brief T-g, T-h): the read model's `levels`, `training` (with `pending` null and non-null)
 * and `managers`, `POST /api/staff/training` with its five codes, and the training read in each status,
 * one frozen provider state per variant. Round 13 (U-e, U-g): `perks` with the discounted costs and the
 * wider manager cover.
 */
const { boolean, equal, integer, regex, string } = MatchersV3;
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
        gauges: characteristics.map((characteristic, i) => ({ characteristic, units: integer(units[i]!), size: integer(40), points: integer(10 * Math.floor(units[i]! / 40)) }))
      };
    });
  /** T[c] from GROUND alone: A = RELIABILITY, B = SAFETY, C = VALUE_FOR_MONEY. */
  const points = (entry: number, professional: number) => ({
    VALUE_FOR_MONEY: integer(10 * Math.floor(professional / 80)),
    COMFORT: integer(0),
    RELIABILITY: integer(10 * Math.floor((entry + professional) / 40)),
    ONBOARD_EXPERIENCE: integer(0),
    EXTRAS: integer(0),
    SAFETY: integer(10 * Math.floor(professional / 40))
  });
  const wages = {
    agencyPerDay: integer(120),
    permanentPerDay: integer(60),
    hiringCost: integer(300),
    entryPerDay: integer(70),
    professionalPerDay: integer(85),
    managerPerDay: integer(160),
    trainingCost: { ENTRY: integer(400), PROFESSIONAL: integer(900), MANAGER: integer(2500) }
  };
  const training = (status: string, trained: unknown) => ({
    requestId: string(TRAINING_ID),
    area: "GROUND",
    step: "ENTRY",
    workers: integer(10),
    cost: integer(4000),
    status,
    trained
  });
  /**
   * The round 10 counts plus the round 12 blocks, examples as the provider states serve them
   * (READY-training.md); `pendingHiring` and `byAsset` are not read by these interactions.
   */
  type Body = { agency: number; permanent: number; idle: number; payroll: number; recruits: number; entry: number; professional: number; managers: number; pending: unknown; managersBlock: Record<string, unknown> };
  const staffBody = (o: Body) => ({
    jobs: integer(37),
    agencyWorkers: integer(o.agency),
    permanentWorkers: integer(o.permanent),
    idleWorkers: integer(o.idle),
    dailyPayroll: integer(o.payroll),
    wages,
    levels: { recruits: integer(o.recruits), entry: perArea(o.entry), professional: perArea(o.professional), managers: integer(o.managers) },
    training: { areas: areas(o.entry, o.professional), points: points(o.entry, o.professional), pending: o.pending },
    managers: o.managersBlock
  });
  const managersBlock = (managers: number, covered: number, overRatio: boolean, surcharge: number) => ({
    managers: integer(managers),
    coverPerManager: integer(40),
    covered: integer(covered),
    savingPerDay: integer(covered * 6),
    overRatio: boolean(overRatio),
    surchargePerDay: integer(surcharge)
  });
  const untrained = (pending: unknown): Body => ({ agency: 27, permanent: 10, idle: 0, payroll: 3840, recruits: 10, entry: 0, professional: 0, managers: 0, pending, managersBlock: managersBlock(0, 0, false, 0) });

  it("GET staff: untrained, training.pending null", () =>
    call(UNTRAINED, "GET /api/staff: untrained staff", "GET", "/api/staff")
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(staffBody(untrained(null))))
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
        b.headers(JSON_HEADERS).jsonBody(staffBody(untrained(training("PAYMENT_PENDING", null))))
      )
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await getStaff()).training?.pending).toEqual({ requestId: TRAINING_ID, area: "GROUND", step: "ENTRY", workers: 10, cost: 4000, status: "PAYMENT_PENDING", trained: null });
      }));

  it("GET staff: trained staff and a manager (gauges, points, managers)", () =>
    call(TRAINED, "GET /api/staff: trained staff and a manager", "GET", "/api/staff")
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody(
          // 4 recruits, GROUND 40 entry and 80 professionals, 1 manager: over the ratio (124 > 40).
          staffBody({ agency: 0, permanent: 125, idle: 88, payroll: 9800, recruits: 4, entry: 40, professional: 80, managers: 1, pending: null, managersBlock: managersBlock(1, 40, true, 40) })
        )
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const s = await getStaff();
        expect(s.levels?.entry.GROUND).toBe(40);
        expect(s.training?.areas[0]).toMatchObject({ area: "GROUND", entry: 40, professional: 80 });
        expect(s.training?.areas[0]?.gauges.map((g) => [g.units, g.points])).toEqual([[120, 30], [80, 20], [40, 10]]);
        expect(s.training?.points).toMatchObject({ RELIABILITY: 30, SAFETY: 20, VALUE_FOR_MONEY: 10 });
        expect(s.managers).toEqual({ managers: 1, coverPerManager: 40, covered: 40, savingPerDay: 240, overRatio: true, surchargePerDay: 40 });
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
    { state: UNTRAINED, code: STAFF_ERRORS.notEnoughTrainableWorkers, status: 409, body: { area: "GROUND", step: "ENTRY", workers: 500 } },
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
    { state: TRAINED, status: "TRAINED", trained: integer(10), expected: 10 },
    { state: "has a rejected training", status: "REJECTED", trained: null, expected: null },
    { state: "has a timed-out training", status: "TIMED_OUT", trained: null, expected: null }
  ];
  for (const r of reads) {
    it(`GET training: ${r.status}`, () => {
      // Each state answers its training (GROUND, ENTRY, 10 workers, 4,000) under the asked id.
      const body = training(r.status, r.trained);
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

describe("web -> staff-service: research perks (round 13)", () => {
  it("GET staff: perks", () =>
    call("has staff research perks", "GET /api/staff: perks", "GET", "/api/staff")
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody({
          jobs: integer(37),
          agencyWorkers: integer(27),
          permanentWorkers: integer(10),
          idleWorkers: integer(0),
          dailyPayroll: integer(3840),
          // 300 − 20 %, and 400, 900, 2,500 − 25 %: the effective costs the previews use.
          wages: {
            agencyPerDay: integer(120),
            permanentPerDay: integer(60),
            hiringCost: equal(240),
            trainingCost: { ENTRY: equal(300), PROFESSIONAL: equal(675), MANAGER: equal(1875) }
          },
          managers: { managers: integer(1), coverPerManager: equal(50), covered: integer(9), savingPerDay: integer(54), overRatio: boolean(false), surchargePerDay: integer(0) },
          perks: { hiringDiscountPercent: equal(20), trainingDiscountPercent: equal(25), managerCoverBonus: equal(10) }
        })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const s = await getStaff();
        expect(s.perks).toEqual({ hiringDiscountPercent: 20, trainingDiscountPercent: 25, managerCoverBonus: 10 });
        expect(s.wages).toMatchObject({ hiringCost: 240, trainingCost: { ENTRY: 300, PROFESSIONAL: 675, MANAGER: 1875 } });
        expect(s.managers?.coverPerManager).toBe(50);
      }));
});
