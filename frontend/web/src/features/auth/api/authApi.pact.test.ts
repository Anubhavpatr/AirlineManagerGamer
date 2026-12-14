// @vitest-environment node
import { MatchersV3 } from "@pact-foundation/pact";
import { describe, expect, it } from "vitest";
import { anonymousHeaders, JSON_HEADERS, useMockServer, webPact } from "../../../shared/testing/pact/webPact";
import { login, register } from "./authApi";

/**
 * Consumer pact `web` -> `auth-service` (ADR 0034): register and log in, anonymous. The auth screen
 * maps no error code (it shows the server's `detail`), so only the successes are interactions.
 */
const { regex, string } = MatchersV3;
const pact = webPact("auth-service");

const USER_ID = "6f1c2b8e-1f7a-4c3e-9b52-0a1d2e3f4a5b";
const authResponse = {
  userId: regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", USER_ID),
  username: string("pilot1"),
  token: regex("[A-Za-z0-9._-]+", "eyJhbGciOiJIUzI1NiJ9.e30.c2lnbmF0dXJl")
};

describe("web -> auth-service", () => {
  it("POST register", async () => {
    await pact
      .addInteraction()
      .given("username pilot1 is free")
      .uponReceiving("POST /api/auth/register")
      .withRequest("POST", "/api/auth/register", (b) =>
        b.headers(anonymousHeaders(true)).jsonBody({ username: "pilot1", email: "pilot1@example.com", password: "correct-horse" })
      )
      .willRespondWith(201, (b) => b.headers(JSON_HEADERS).jsonBody(authResponse))
      .executeTest(async (server) => {
        useMockServer(server, { anonymous: true });
        const user = await register("pilot1", "pilot1@example.com", "correct-horse");
        expect(user).toEqual({ userId: USER_ID, username: "pilot1", token: "eyJhbGciOiJIUzI1NiJ9.e30.c2lnbmF0dXJl" });
      });
  });

  it("POST login", async () => {
    await pact
      .addInteraction()
      .given("user pilot1 exists with password correct-horse")
      .uponReceiving("POST /api/auth/login")
      .withRequest("POST", "/api/auth/login", (b) =>
        b.headers(anonymousHeaders(true)).jsonBody({ username: "pilot1", password: "correct-horse" })
      )
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(authResponse))
      .executeTest(async (server) => {
        useMockServer(server, { anonymous: true });
        const user = await login("pilot1", "correct-horse");
        expect(user.userId).toBe(USER_ID);
        expect(user.token.length).toBeGreaterThan(0);
      });
  });
});
