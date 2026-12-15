// @vitest-environment node
import { MatchersV3 } from "@pact-foundation/pact";
import { describe, expect, it } from "vitest";
import { authHeaders, JSON_HEADERS, playerState, useMockServer, webPact } from "../../../shared/testing/pact/webPact";
import { getCashFlowSummary, getWallet } from "./walletApi";

/**
 * Consumer pact `web` -> `wallet-service` (ADR 0034): the currency bar. `playerId` is optional in the
 * schema and no screen reads it, so it is not in the pact. No error code is mapped. Round 13 (U-f, U-g):
 * the cash-flow summary with a `cargo` category.
 */
const { arrayContaining, equal, integer, regex } = MatchersV3;
const pact = webPact("wallet-service");

describe("web -> wallet-service", () => {
  it("GET wallet", async () => {
    await pact
      .addInteraction()
      .given(playerState("has a wallet"))
      .uponReceiving("GET /api/wallets/me")
      .withRequest("GET", "/api/wallets/me", (b) => b.headers(authHeaders()))
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody({
          cash: integer(51003523),
          credits: integer(1),
          prestige: integer(2800),
          researchPoints: integer(26200000)
        })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const wallet = await getWallet();
        expect(wallet).toEqual({ cash: 51003523, credits: 1, prestige: 2800, researchPoints: 26200000 });
      });
  });
});

describe("web -> wallet-service: cash-flow summary (round 13)", () => {
  const instant = (example: string) => regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z", example);

  it("GET wallet summary: a cargo category", async () => {
    await pact
      .addInteraction()
      .given(playerState("has cargo income"))
      .uponReceiving("GET /api/wallets/me/summary: cargo category")
      .withRequest("GET", "/api/wallets/me/summary", (b) => b.headers(authHeaders()))
      .willRespondWith(200, (b) =>
        b.headers(JSON_HEADERS).jsonBody({
          from: instant("2026-12-08T00:00:00Z"),
          to: instant("2026-12-15T00:00:00Z"),
          income: integer(56304),
          expenses: integer(0),
          net: integer(56304),
          byCategory: arrayContaining({ category: equal("cargo"), income: integer(56304), expenses: integer(0), net: integer(56304), count: integer(1) })
        })
      )
      .executeTest(async (server) => {
        useMockServer(server);
        const summary = await getCashFlowSummary();
        expect(summary.byCategory.find((c) => c.category === "cargo")).toEqual({ category: "cargo", income: 56304, expenses: 0, net: 56304, count: 1 });
      });
  });
});
