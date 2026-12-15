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
  getLab,
  getLabConversion,
  getResearch,
  getResearchOverview,
  convertResearchPoints,
  RESEARCH_ERRORS,
  startResearch
} from "./researchApi";

/**
 * Consumer pact `web` -> `research-service` (ADR 0034): the Research page and the Lab. The overview
 * (with and without a running research: `active` null), one item with its start and completion
 * instants, starting a research and the four start errors, today's Lab terms, a conversion and its
 * two errors, and a conversion read back while its payment is pending (`cancelReason` null). Round 13
 * (U-a, U-g): the `CARGO` track with a freighter that can start and a cargo service unlock.
 */
const { arrayContaining, boolean, eachLike, equal, integer, regex, string } = MatchersV3;
const pact = webPact("research-service");

const STATUS = (example: string) => regex("LOCKED|AVAILABLE|PAYMENT_PENDING|IN_PROGRESS|DONE", example);
const INSTANT = regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z", "2031-01-05T10:00:00Z");
const CONVERSION_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e66";
const REQUEST_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e77";

const item = {
  researchId: string("AIR-NS-260"),
  track: string("AIRCRAFT"),
  level: integer(2),
  kind: string("AIRCRAFT"),
  name: string("Norrsky Fjord 260"),
  cost: integer(2375000),
  durationSeconds: integer(3600),
  prerequisites: eachLike(string("AIR-NS-230"), 1),
  status: STATUS("LOCKED"),
  effects: eachLike({ kind: string("AIRCRAFT_UNLOCK"), ref: string("NS-260") }, 1)
};
const overview = (active: unknown) => ({
  labLevel: integer(1),
  dailyBudget: integer(300000),
  active,
  totals: { auditDiscountPercent: integer(10), simulationDiscountPercent: integer(15), cargoUnlocked: boolean(true) },
  items: eachLike(item, 1)
});

function request(state: string, description: string, method: string, path: string, body?: unknown) {
  return pact
    .addInteraction()
    .given(playerState(state))
    .uponReceiving(description)
    .withRequest(method, path, (b) => {
      b.headers(authHeaders(body !== undefined));
      if (body !== undefined) b.jsonBody(body);
    });
}

describe("web -> research-service", () => {
  it("GET research", async () => {
    await request("is researching GEN-LAB-1", "GET /api/research", "GET", "/api/research")
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody(overview({ researchId: string("GEN-LAB-1"), status: STATUS("IN_PROGRESS"), completesAt: INSTANT }))
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const result = await getResearchOverview();
        expect(result.active).toEqual({ researchId: "GEN-LAB-1", status: "IN_PROGRESS", completesAt: "2031-01-05T10:00:00Z" });
        expect(result.items[0]).toMatchObject({ researchId: "AIR-NS-260", status: "LOCKED", prerequisites: ["AIR-NS-230"] });
        expect(result.totals.cargoUnlocked).toBe(true);
      });
  });

  it("GET research: active null", async () => {
    await request("is researching nothing", "GET /api/research: active null", "GET", "/api/research")
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(overview(null)))
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await getResearchOverview()).active).toBeNull();
      });
  });

  it("GET research item", async () => {
    await request("is researching GEN-LAB-1", "GET /api/research/{researchId}", "GET", "/api/research/AIR-NS-260")
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody({ ...item, status: STATUS("IN_PROGRESS"), startedAt: INSTANT, completesAt: INSTANT })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const result = await getResearch("AIR-NS-260");
        expect(result).toMatchObject({ status: "IN_PROGRESS", startedAt: "2031-01-05T10:00:00Z", completesAt: "2031-01-05T10:00:00Z" });
      });
  });

  it("GET research item: research.not_found", async () => {
    await request("is researching GEN-LAB-1", "GET /api/research/{researchId}: research.not_found", "GET", "/api/research/GEN-NOPE-1")
      .willRespondWith(404, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(RESEARCH_ERRORS.notFound)))
      .executeTest(async (server) => {
        useMockServer(server);
        await expect(getResearch("GEN-NOPE-1")).rejects.toMatchObject({ status: 404, code: RESEARCH_ERRORS.notFound });
      });
  });

  it("POST start", async () => {
    await request("can start GEN-LAB-2", "POST /api/research/{researchId}/start", "POST", "/api/research/GEN-LAB-2/start")
      .willRespondWith(202, (b) =>
        b.headers(JSON_HEADERS).jsonBody({ researchId: string("GEN-LAB-2"), requestId: string(REQUEST_ID), status: STATUS("PAYMENT_PENDING") })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await startResearch("GEN-LAB-2")).toEqual({ researchId: "GEN-LAB-2", requestId: REQUEST_ID, status: "PAYMENT_PENDING" });
      });
  });

  const startErrors = [
    { code: RESEARCH_ERRORS.notFound, status: 404, id: "GEN-NOPE-9" },
    { code: RESEARCH_ERRORS.locked, status: 409, id: "GEN-LAB-4" },
    { code: RESEARCH_ERRORS.alreadyDone, status: 409, id: "GEN-LAB-1" },
    { code: RESEARCH_ERRORS.busy, status: 409, id: "GEN-BANK-1" }
  ];
  for (const e of startErrors) {
    it(`POST start: ${e.code}`, async () => {
      await request("cannot start some researches", `POST /api/research/{researchId}/start: ${e.code}`, "POST", `/api/research/${e.id}/start`)
        .willRespondWith(e.status, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(e.code)))
        .executeTest(async (server) => {
          useMockServer(server);
          await expect(startResearch(e.id)).rejects.toMatchObject({ status: e.status, code: e.code });
        });
    });
  }

  it("GET lab", async () => {
    await request("has the Lab open today", "GET /api/research/lab", "GET", "/api/research/lab")
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody({ ratePerMille: integer(734), minRp: integer(100000), maxRp: integer(2000000), convertedToday: boolean(false) })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        expect(await getLab()).toEqual({ ratePerMille: 734, minRp: 100000, maxRp: 2000000, convertedToday: false });
      });
  });

  it("POST lab conversion", async () => {
    await request("has the Lab open today", "POST /api/research/lab/conversions", "POST", "/api/research/lab/conversions", { rp: 500000 })
      .willRespondWith(202, (b) =>
        b.headers(JSON_HEADERS).jsonBody({ conversionId: string(CONVERSION_ID), status: string("PAYMENT_PENDING"), rp: integer(500000), expectedCash: integer(367000) })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const accepted = await convertResearchPoints(500000);
        expect(accepted).toMatchObject({ conversionId: CONVERSION_ID, rp: 500000 });
      });
  });

  const labErrors = [
    { code: RESEARCH_ERRORS.labAmountOutOfRange, status: 400, rp: 5, state: "has the Lab open today" },
    { code: RESEARCH_ERRORS.labLimit, status: 409, rp: 500000, state: "has converted today" }
  ];
  for (const e of labErrors) {
    it(`POST lab conversion: ${e.code}`, async () => {
      await request(e.state, `POST /api/research/lab/conversions: ${e.code}`, "POST", "/api/research/lab/conversions", { rp: e.rp })
        .willRespondWith(e.status, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(e.code)))
        .executeTest(async (server) => {
          useMockServer(server);
          await expect(convertResearchPoints(e.rp)).rejects.toMatchObject({ status: e.status, code: e.code });
        });
    });
  }

  it("GET lab conversion: cancelReason null", async () => {
    await request("has a pending conversion", "GET /api/research/lab/conversions/{conversionId}: cancelReason null", "GET", `/api/research/lab/conversions/${CONVERSION_ID}`)
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody({ conversionId: string(CONVERSION_ID), status: string("PAYMENT_PENDING"), rp: integer(500000), cash: integer(367000), cancelReason: null })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const conversion = await getLabConversion(CONVERSION_ID);
        expect(conversion).toMatchObject({ status: "PAYMENT_PENDING", rp: 500000, cancelReason: null });
      });
  });
});

describe("web -> research-service: the cargo track (round 13)", () => {
  it("GET research: cargo track", async () => {
    const cargoItem = { track: equal("CARGO"), level: integer(1), prerequisites: arrayContaining(equal("GEN-CARGO-1")) };
    await request("sees the cargo track", "GET /api/research: cargo track", "GET", "/api/research")
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody({
          ...overview(null),
          items: arrayContaining(
            {
              ...cargoItem,
              researchId: equal("CRG-KF-20"),
              kind: string("AIRCRAFT"),
              name: string("Kestrel 20F"),
              cost: integer(500000),
              durationSeconds: integer(600),
              status: equal("AVAILABLE"),
              effects: arrayContaining({ kind: equal("AIRCRAFT_UNLOCK"), ref: equal("KF-20") })
            },
            {
              ...cargoItem,
              researchId: equal("CRG-SVC-COLD_CHAIN"),
              kind: string("SERVICE"),
              name: string("Cold chain"),
              cost: integer(600000),
              durationSeconds: integer(900),
              status: STATUS("AVAILABLE"),
              effects: arrayContaining(
                { kind: equal("CARGO_SERVICE_UNLOCK"), ref: equal("COLD_CHAIN:BUDGET") },
                { kind: equal("CARGO_SERVICE_UNLOCK"), ref: equal("COLD_CHAIN:PREMIUM") }
              )
            }
          )
        })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const { items } = await getResearchOverview();
        expect(items.find((i) => i.researchId === "CRG-KF-20")).toMatchObject({ track: "CARGO", status: "AVAILABLE", effects: [{ kind: "AIRCRAFT_UNLOCK", ref: "KF-20" }] });
        expect(items.find((i) => i.researchId === "CRG-SVC-COLD_CHAIN")?.effects.map((e) => e.ref)).toEqual(["COLD_CHAIN:BUDGET", "COLD_CHAIN:PREMIUM"]);
      });
  });
});
