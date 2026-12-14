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
import { getHiring, getStaff, hireStaff, retireStaff } from "./staffApi";

/**
 * Consumer pact `web` -> `staff-service` (ADR 0034, round 10 Part 2): the staff body (with and
 * without `pendingHiring`), hiring and its status, retirement, and each `staff.*` error code of the
 * brief (READY-staff-api.md). Calls the real api functions of `staffApi.ts` (feature/staff-ui), so the
 * requests are the ones the page sends and the answers go through the page's zod schemas. The round 10
 * integrator replaced the Pact agent's local request helpers with them; the interactions are unchanged.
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
