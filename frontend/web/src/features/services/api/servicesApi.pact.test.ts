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
import { changeService, getServiceCatalogue, getServices, SERVICES_ERRORS } from "./servicesApi";

/**
 * Consumer pact `web` -> `operations-service` for the Services page (round 11, brief S-d and S-e):
 * the services read model in each frozen provider state (default; a pending change; LOUNGES premium
 * unlocked; LOUNGES changed today, i.e. the cooldown), the static catalogue, a change, and each of
 * the four `operations.*` codes the page maps. Calls the real api functions of `servicesApi.ts`.
 *
 * The default state lists twelve services with nothing pending (`eachLike`, at least twelve). The other
 * states pin the one service the screen reads with `arrayContaining` (decision 14 of
 * agent-servicesui.md): the provider may set any other service as it likes. Nullable fields the screen
 * reads: `nextSetting`, `effectiveFrom`, `changeableAt` (null in the default state, set in the others).
 * `gameDay` null has no frozen state and is covered by the schema tests only.
 */
const { arrayContaining, boolean, eachLike, equal, integer, regex, string } = MatchersV3;
const pact = webPact("operations-service");

const DATE = regex("\\d{4}-\\d{2}-\\d{2}", "2026-12-14");
const INSTANT = regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z", "2026-12-15T00:00:00Z");
/** `effectiveFrom`: a game date, or an instant (the brief does not say which; the page reads both). */
const EFFECTIVE_FROM = regex("\\d{4}-\\d{2}-\\d{2}(T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z)?", "2026-12-15");
const GROUP = (g: string) => regex("GROUND|CABIN|PARTNERS", g);
const CHARACTERISTIC = (c: string) => regex("VALUE_FOR_MONEY|COMFORT|RELIABILITY|ONBOARD_EXPERIENCE|EXTRAS|SAFETY", c);

const DEFAULT = "has default services";
const PENDING = "has services with a pending change";
const PREMIUM = "has the LOUNGES premium setting unlocked";
const CHANGED = "changed LOUNGES today";

const neutral = {
  serviceId: string("DESKS"),
  group: GROUP("GROUND"),
  setting: integer(0),
  nextSetting: null,
  effectiveFrom: null,
  changeableAt: null,
  budgetUnlocked: boolean(false),
  premiumUnlocked: boolean(false)
};
const lounges = (overrides: Record<string, unknown>) => ({ ...neutral, serviceId: equal("LOUNGES"), group: GROUP("GROUND"), ...overrides });

const body = (services: unknown) => ({
  gameDay: DATE,
  services,
  points: {
    VALUE_FOR_MONEY: integer(0),
    COMFORT: integer(0),
    RELIABILITY: integer(0),
    ONBOARD_EXPERIENCE: integer(0),
    EXTRAS: integer(0),
    SAFETY: integer(0)
  },
  costPerPassenger: integer(0)
});

function call(state: string, description: string, method: string, path: string, requestBody?: unknown) {
  return pact
    .addInteraction()
    .given(playerState(state))
    .uponReceiving(description)
    .withRequest(method, path, (b) => {
      b.headers(authHeaders(requestBody !== undefined));
      if (requestBody !== undefined) b.jsonBody(requestBody);
    });
}
function ok(state: string, description: string, method: string, path: string, response: unknown, run: () => Promise<void>, requestBody?: unknown) {
  return call(state, description, method, path, requestBody)
    .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(response))
    .executeTest(async (server) => {
      useMockServer(server);
      await run();
    });
}
function failure(state: string, path: string, setting: number, status: number, code: string, run: () => Promise<unknown>, extra: Record<string, unknown> = {}, expected: Record<string, unknown> = {}) {
  return call(state, `PUT /api/operations/services/{serviceId}: ${code}`, "PUT", path, { setting })
    .willRespondWith(status, (b) => b.headers(PROBLEM_HEADERS).jsonBody({ ...problem(code), ...extra }))
    .executeTest(async (server) => {
      useMockServer(server);
      await expect(run()).rejects.toMatchObject({ status, code, ...expected });
    });
}

describe("web -> operations-service: services", () => {
  it("GET services: default (twelve at 0, nothing pending)", () =>
    ok(DEFAULT, "GET /api/operations/services", "GET", "/api/operations/services", body(eachLike(neutral, 12)), async () => {
      const s = await getServices();
      expect(s.services).toHaveLength(12);
      expect(s.services[0]).toEqual({ serviceId: "DESKS", group: "GROUND", setting: 0, nextSetting: null, effectiveFrom: null, changeableAt: null, budgetUnlocked: false, premiumUnlocked: false });
      expect(s).toMatchObject({ gameDay: "2026-12-14", costPerPassenger: 0, points: { COMFORT: 0 } });
    }));

  it("GET services: a pending change (nextSetting, effectiveFrom, changeableAt)", () =>
    ok(PENDING, "GET /api/operations/services: a pending change", "GET", "/api/operations/services",
      body(arrayContaining({ ...neutral, serviceId: string("LOUNGES"), nextSetting: integer(1), effectiveFrom: EFFECTIVE_FROM, changeableAt: INSTANT })),
      async () => {
        const pending = (await getServices()).services.find((s) => s.nextSetting !== null);
        expect(pending).toMatchObject({ nextSetting: 1, effectiveFrom: "2026-12-15", changeableAt: "2026-12-15T00:00:00Z" });
      }));

  it("GET services: LOUNGES premium unlocked", () =>
    ok(PREMIUM, "GET /api/operations/services: LOUNGES premium unlocked", "GET", "/api/operations/services", body(arrayContaining(lounges({ premiumUnlocked: equal(true) }))), async () => {
      expect((await getServices()).services.find((s) => s.serviceId === "LOUNGES")?.premiumUnlocked).toBe(true);
    }));

  it("GET services: LOUNGES in its cooldown", () =>
    ok(CHANGED, "GET /api/operations/services: LOUNGES changed today", "GET", "/api/operations/services",
      body(arrayContaining(lounges({ nextSetting: integer(1), effectiveFrom: EFFECTIVE_FROM, changeableAt: INSTANT }))),
      async () => {
        expect((await getServices()).services.find((s) => s.serviceId === "LOUNGES")?.changeableAt).toBe("2026-12-15T00:00:00Z");
      }));

  it("GET catalogue", () =>
    ok(DEFAULT, "GET /api/operations/services/catalogue", "GET", "/api/operations/services/catalogue",
      eachLike(
        {
          serviceId: string("LOUNGES"),
          group: GROUP("GROUND"),
          mainCharacteristic: CHARACTERISTIC("COMFORT"),
          mainPerStep: integer(14),
          counterCharacteristic: CHARACTERISTIC("VALUE_FOR_MONEY"),
          counterPerStep: integer(7),
          costPerStep: integer(2)
        },
        12
      ),
      async () => {
        const c = await getServiceCatalogue();
        expect(c).toHaveLength(12);
        expect(c[0]).toEqual({ serviceId: "LOUNGES", group: "GROUND", mainCharacteristic: "COMFORT", mainPerStep: 14, counterCharacteristic: "VALUE_FOR_MONEY", counterPerStep: 7, costPerStep: 2 });
      }));

  it("PUT a service", () =>
    ok(DEFAULT, "PUT /api/operations/services/{serviceId}", "PUT", "/api/operations/services/LOUNGES",
      body(arrayContaining(lounges({ nextSetting: integer(1), effectiveFrom: EFFECTIVE_FROM, changeableAt: INSTANT }))),
      async () => {
        const s = await changeService("LOUNGES", 1);
        expect(s.services.find((x) => x.serviceId === "LOUNGES")?.nextSetting).toBe(1);
      },
      { setting: 1 }));

  it(`PUT: ${SERVICES_ERRORS.unknownService}`, () =>
    failure(DEFAULT, "/api/operations/services/NO_SUCH_SERVICE", 1, 404, SERVICES_ERRORS.unknownService, () => changeService("NO_SUCH_SERVICE", 1)));

  it(`PUT: ${SERVICES_ERRORS.invalidSetting}`, () =>
    failure(DEFAULT, "/api/operations/services/LOUNGES", 3, 400, SERVICES_ERRORS.invalidSetting, () => changeService("LOUNGES", 3)));

  it(`PUT: ${SERVICES_ERRORS.settingLocked}`, () =>
    failure(DEFAULT, "/api/operations/services/LOUNGES", 2, 409, SERVICES_ERRORS.settingLocked, () => changeService("LOUNGES", 2)));

  it(`PUT: ${SERVICES_ERRORS.changeCooldown}`, () =>
    // The page shows the ProblemDetail's `changeableAt` (S-d: "like the spending cooldown").
    failure(CHANGED, "/api/operations/services/LOUNGES", -1, 409, SERVICES_ERRORS.changeCooldown, () => changeService("LOUNGES", -1), { changeableAt: INSTANT }, {
      properties: expect.objectContaining({ changeableAt: "2026-12-15T00:00:00Z" })
    }));
});
