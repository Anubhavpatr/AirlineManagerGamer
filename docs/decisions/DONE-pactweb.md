# DONE: Pact agent, round 10 Part 1 (frontend pacts), branch `feature/pact-web`

Brief: `docs/next/round-10-brief.md` P10-a to P10-d. ADR 0034. Decisions D1–D31 in `agent-pactweb.md`.
Nothing pushed. `feature/staff` merged twice (`--no-ff`, no conflicts), the second time to pick up its later
wallet test fix and docs.

## Built

- **Consumer `web` with pact-js 17.1.4** (`PactV4`, spec V4): `npm run test:pact` (deletes
  `contracts/pacts/web-*.json`, then runs `vitest.pact.config.ts`), `npm test` excludes `*.pact.test.ts`. Node 24
  in the frontend Dockerfile and in the CI frontend, contracts and e2e jobs.
- **Base URL seam:** `httpClient.ts` reads the base URL through a function; `shared/api/testing.ts` exports
  `setApiBaseUrlForTests`. Default unchanged. This is the only main-code change for the pacts.
- **Helpers** `src/shared/testing/pact/webPact.ts`; examples in `READY-pact-web.md`.
- **CI:** the `contracts` job runs `npm ci` + `npm run test:pact` before the drift check.
- **Provider verification:** `WebHttpPactProviderTest` in progression, auth, player, wallet, home-view, banking,
  research, network, fleet, operations and staff; the `web` states were added to world's `WorldHttpPactProviderTest`.
  Every `<Self>MessagePactProviderTest` now filters `Asynchronous/Messages`.
- **Docs:** ADR 0034 (frontend pacts, P10-c inventory, no Pact Broker with reasons and revisit trigger),
  ARCHITECTURE.md sections 10 and 13, `contracts/README.md`.

## Pact pairs (consumer `web`, 172 interactions)

| File | Interactions | Provider test |
|---|---|---|
| `web-auth-service.json` | 2 | `WebHttpPactProviderTest` |
| `web-banking-service.json` | 25 (incl. loan extension and its 4 errors) | `WebHttpPactProviderTest` |
| `web-fleet-service.json` | 32 (all 16 `FLEET_ERRORS`) | `WebHttpPactProviderTest` |
| `web-home-view-service.json` | 11 | `WebHttpPactProviderTest` |
| `web-network-service.json` | 25 | `WebHttpPactProviderTest` |
| `web-operations-service.json` | 21 | `WebHttpPactProviderTest` |
| `web-player-service.json` | 8 | `WebHttpPactProviderTest` |
| `web-progression-service.json` | 14 | `WebHttpPactProviderTest` |
| `web-research-service.json` | 14 | `WebHttpPactProviderTest` |
| `web-staff-service.json` | 11 | `WebHttpPactProviderTest` |
| `web-wallet-service.json` | 1 | `WebHttpPactProviderTest` |
| `web-world-service.json` | 8 | `WorldHttpPactProviderTest` (17 incl. service-to-service) |

Staff and loan-extension consumer tests use local request helpers built from READY-staff-api.md. The api
modules come with `feature/staff-ui`; when they land, the tests should call them and keep the interactions.

## Removals (P10-c), each its own commit naming the interactions

- Frontend test cases: `worldApi.test.ts` 6, `networkApi.test.ts` 5, `networkApi.hubs.test.ts` 9,
  `fleetApi.test.ts` + `fleetApi.round6.test.ts` 6, `profileApi.test.ts` 4, `authApi.test.ts` 1. Cases kept for
  URL encoding, contract-breaking bodies, invalid samples, and nulls the provider never sends (ADR 0034 table).
- No backend test was removed: every listener and world-client test also covers variants a pact cannot express
  (ignored types, DLT, caching, transaction guard). Verdicts are in ADR 0034.
- Round 9 clean-up: `previousStars`/`previousPosition` and their two null interactions were removed from
  `ProgressionEventsPactTest`, with their two orphaned `@PactVerifyProvider` methods; the file was regenerated.

## Checks run (all locally, no Docker)

- `npm run test:pact` twice: 12 files, 172 tests passed; the second run left `contracts/pacts` unchanged
  (`git diff --exit-code`).
- `npm run build`: passed (`tsc -b` clean).
- `npm test`: 720/721 while Gradle loaded the machine; the failing
  `FleetPage.round6.test.tsx > says 'still arriving'…` passes alone (11/11). It is a load-dependent timing test, not
  this agent's file (D15, D31).
- `./gradlew pactConsumerTests`: BUILD SUCCESSFUL. No content drift; pact-jvm rewrote the files with CRLF in the
  working copy only, and `.gitattributes` normalises them.
- `./gradlew :services:<svc>:test --rerun` for progression, auth, player, wallet, home-view, world, banking,
  research, network, fleet, operations, staff: all web provider verifications pass (counts above).
  wallet-service first failed two `CashFlow*` tests (9 vs 10 categories, from the first staff merge). After
  merging `feature/staff` again (its commit `0696a57` fixes them), `:services:wallet-service:test --rerun` passes.

## Deviations and findings

- **Real mismatch fixed:** operations-service dropped `faresChangeableAt` when null (class-level `NON_NULL`),
  and the web schema requires the key. Fix: `@JsonInclude(ALWAYS)` on that field in `MarketResponse`, commit
  `0cd3b96`. The file belongs to the staff agent, so expect a possible trivial merge there (D21).
- Added the missing `world.airport_not_found` interaction (D25).
- P10-c applied per test case, not per file (D26).
- pact-js 17.1.4 does export `datetime`; we still use `regex` for instants (D2). The mock server type is
  `V3MockServer`.
- Gradle `test` does not take `contracts/pacts` as an input, so run providers with `--rerun` locally (D29).

## Not verified locally

- The CI `contracts` job as a whole (setup-node 24, `npm ci` on Linux with the lock file's pact-core binaries)
  and the frontend Docker image on `node:24-alpine` (no Docker run, per the standing rules).
- `./gradlew build` across all services in one run, and `./gradlew integrationTest` (Testcontainers).
- Interplay with `feature/staff-ui` (not merged here).
