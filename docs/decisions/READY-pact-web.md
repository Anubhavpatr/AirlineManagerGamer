# READY: frontend pacts (round 10 Part 1, consumer `web`)

The foundation is on `feature/pact-web` (ADR 0034 follows on this branch). Decisions:
[`agent-pactweb.md`](agent-pactweb.md).

## What exists

| Piece | Where |
|---|---|
| Dependency | `@pact-foundation/pact` **17.1.4** (dev, exact), `engines.node >= 22`; CI `frontend`, `contracts`, `e2e` on Node **24**; `frontend/web/Dockerfile` `node:24-alpine` |
| Base URL seam | `src/shared/api/httpClient.ts` reads `apiBaseUrl()`; `src/shared/api/testing.ts` exports `setApiBaseUrlForTests(url \| null)`; default `VITE_API_BASE_URL ?? "/api"` |
| Runner | `npm run test:pact` = `node scripts/clean-web-pacts.mjs` (deletes `contracts/pacts/web-*.json`) then `vitest run --config vitest.pact.config.ts` (only `src/**/*.pact.test.ts`, Node, one file at a time). `npm test` excludes `*.pact.test.ts`. |
| CI | `contracts` job: setup-node 24, `npm ci` + `npm run test:pact` in `frontend/web`, then the existing drift check on `contracts/pacts` |
| Proof pair | `web` -> `progression-service`: `contracts/pacts/web-progression-service.json`, verified by `services/progression-service/.../contract/pact/WebHttpPactProviderTest.java` |

## Helpers (`frontend/web/src/shared/testing/pact/webPact.ts`)

| Name | Use |
|---|---|
| `webPact(provider)` | `new PactV4({ consumer: "web", provider, dir: <repo>/contracts/pacts, spec: V4, logLevel: "warn" })` |
| `PACT_PLAYER_ID` | `11111111-2222-4333-8444-555555555555`, the one player of every `web` pact (the provider's mocked `JwtDecoder` uses it as `sub`) |
| `playerLoggedIn()` / `playerState(rest)` | provider state names `player <uuid> is logged in` / `player <uuid> is logged in and <rest>` |
| `bearer()`, `authHeaders(withBody)`, `anonymousHeaders(withBody)` | `Authorization` = `regex("Bearer [A-Za-z0-9._-]+", "Bearer pact.token")`, plus the `Accept` / `Content-Type` the http client sends |
| `JSON_HEADERS`, `PROBLEM_HEADERS`, `problem(code)` | response `Content-Type` (regex) and a ProblemDetail body that pins only `code` |
| `useMockServer(server, { anonymous? })` | first line inside `executeTest`: points the real client at `${server.url}/api` with the example token |

## Example: consumer test (copy from `src/features/progression/api/progressionApi.pact.test.ts`)

```ts
// @vitest-environment node
const pact = webPact("progression-service");

it("GET standing: next null", async () => {
  await pact
    .addInteraction()
    .given(playerState("has ten stars"))
    .uponReceiving("GET /api/progression/standing: next null")
    .withRequest("GET", "/api/progression/standing", (b) => b.headers(authHeaders()))
    .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody({ stars: integer(10), /* every field the zod schema requires */ next: null }))
    .executeTest(async (server) => {
      useMockServer(server);
      expect((await getStanding()).next).toBeNull();   // the REAL api function and zod schema
    });
});
```

Errors: `.willRespondWith(409, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem("progression.points_unavailable")))`
and `await expect(call).rejects.toMatchObject({ status: 409, code })`. Descriptions: `"<METHOD> <path>"`,
`"<METHOD> <path>: <field> null"`, `"<METHOD> <path>: <error code>"`.

## Example: provider verification (copy from `services/progression-service/.../contract/pact/WebHttpPactProviderTest.java`)

```java
@Tag("pact-provider")
@Provider("progression-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Synchronous/HTTP", filter = InteractionFilter.ByInteractionType.class)
@WebMvcTest(properties = { "app.jwt.secret=test-secret-test-secret-test-secret-123", "app.jwt.issuer=airline-manager-auth" })
@Import(SecurityConfig.class)
class WebHttpPactProviderTest {
    static final String PLAYER_ID = "11111111-2222-4333-8444-555555555555";
    static final String LOGGED_IN = "player " + PLAYER_ID + " is logged in";
    @Autowired MockMvc mockMvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean GetStandingQuery standing;          // every port the controllers need

    @BeforeEach
    void target(PactVerificationContext context) {
        given(jwtDecoder.decode(anyString())).willAnswer(i -> Jwt.withTokenValue(i.getArgument(0))
                .header("alg", "HS256").subject(PLAYER_ID).build());
        context.setTarget(new MockMvcTestTarget(mockMvc));
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) { context.verifyInteraction(); }

    @State(LOGGED_IN + " and has ten stars")
    void tenStars() { given(standing.standing(PLAYER)).willReturn(new StandingView(10, Tier.GLOBAL, 9_000_000, DAY, days, null)); }
}
```

The service's `*MessagePactProviderTest` gets `@PactFilter(value = "Asynchronous/Messages", filter =
InteractionFilter.ByInteractionType.class)` because `web-<service>.json` names the same provider.

## Commands

```powershell
cd frontend/web; npm run test:pact                  # regenerate contracts/pacts/web-*.json; commit them
.\gradlew :services:progression-service:test         # provider verification included (tag pact-provider)
```
