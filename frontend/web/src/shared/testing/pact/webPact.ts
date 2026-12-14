import { MatchersV3, PactV4, SpecificationVersion } from "@pact-foundation/pact";
import type { TemplateHeaders, V3MockServer } from "@pact-foundation/pact";
import { configureHttpClient } from "../../api/httpClient";
import { setApiBaseUrlForTests } from "../../api/testing";

/**
 * Helpers of the frontend's Pact consumer tests (consumer `web`, ADR 0034, round 10 brief P10-a).
 * A pact test calls the REAL api function, so the request is the one the app sends and the response
 * is parsed by the REAL zod schema; these helpers only build the pact and point the client at the
 * mock server. Fixed examples only: two runs must write the same bytes.
 */

/** contracts/pacts at the repository root (this file is frontend/web/src/shared/testing/pact/). */
export const PACT_DIR = filePath(new URL("../../../../../../contracts/pacts", import.meta.url));

/** The one player every `web` pact logs in as (the provider's mocked JwtDecoder uses it as `sub`). */
export const PACT_PLAYER_ID = "11111111-2222-4333-8444-555555555555";

/** The example token the mock server sees; any bearer token of the same shape matches. */
export const PACT_TOKEN = "pact.token";

/** Provider state of every authenticated interaction: `player <uuid> is logged in`. */
export function playerLoggedIn(playerId: string = PACT_PLAYER_ID): string {
  return `player ${playerId} is logged in`;
}

/** A provider state that adds to the login: `player <uuid> is logged in and <rest>`. */
export function playerState(rest: string, playerId: string = PACT_PLAYER_ID): string {
  return `${playerLoggedIn(playerId)} and ${rest}`;
}

/** `Authorization` request header: matched by shape, example `Bearer pact.token`. */
export function bearer() {
  return MatchersV3.regex("Bearer [A-Za-z0-9._-]+", `Bearer ${PACT_TOKEN}`);
}

/** Request headers of an authenticated call (what httpClient sends). */
export function authHeaders(withBody = false): TemplateHeaders {
  const headers: TemplateHeaders = { Authorization: bearer(), Accept: "application/json" };
  if (withBody) headers["Content-Type"] = "application/json";
  return headers;
}

/** Request headers of an anonymous call (login, register). */
export function anonymousHeaders(withBody = false): Record<string, string> {
  const headers: Record<string, string> = { Accept: "application/json" };
  if (withBody) headers["Content-Type"] = "application/json";
  return headers;
}

/** Response header of a ProblemDetail (Spring sends `application/problem+json`). */
export const PROBLEM_HEADERS = {
  "Content-Type": MatchersV3.regex("application/problem\\+json.*", "application/problem+json")
};

/** Response header of a JSON body (Spring may add a charset). */
export const JSON_HEADERS = {
  "Content-Type": MatchersV3.regex("application/json.*", "application/json")
};

/** The only part of a ProblemDetail the client reads: the stable `code` (exact). */
export function problem(code: string) {
  return { code: MatchersV3.equal(code) };
}

/** A pact between the frontend (`web`) and one service, V4, written to contracts/pacts. */
export function webPact(provider: string): PactV4 {
  return new PactV4({
    consumer: "web",
    provider,
    dir: PACT_DIR,
    spec: SpecificationVersion.SPECIFICATION_VERSION_V4,
    logLevel: "warn"
  });
}

/**
 * Points the real http client at the mock server, with the example token. Call first inside
 * `executeTest`; `anonymous` sends no token (login, register).
 */
export function useMockServer(mockserver: V3MockServer, options: { anonymous?: boolean } = {}): void {
  setApiBaseUrlForTests(`${mockserver.url}/api`);
  configureHttpClient({ token: () => (options.anonymous ? null : PACT_TOKEN), onUnauthorized: () => {} });
}

function filePath(url: URL): string {
  // file:///C:/x on Windows becomes C:/x; file:///x elsewhere stays /x.
  return decodeURIComponent(url.pathname).replace(/^\/([A-Za-z]:)/, "$1");
}
