// @vitest-environment node
import { MatchersV3 } from "@pact-foundation/pact";
import { describe, expect, it } from "vitest";
import { authHeaders, JSON_HEADERS, playerState, useMockServer, webPact } from "../../../shared/testing/pact/webPact";
import { getWallet } from "./walletApi";

/**
 * Consumer pact `web` -> `wallet-service` (ADR 0034): the currency bar. `playerId` is optional in the
 * schema and no screen reads it, so it is not in the pact. No error code is mapped.
 */
const { integer } = MatchersV3;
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
