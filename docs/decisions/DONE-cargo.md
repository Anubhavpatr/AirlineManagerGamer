# DONE: cargo agent (round 13, branch `feature/cargo`)

## Built

`services/cargo-service` (port 8093, schema `cargo`, gateway `/api/cargo/**`):

- **Markets:** one per route, with a demand in tonnes, a reference rate and the player's rate.
- **Cargo services:** six, with settings -2..+2, the characteristics `TRANSIT` and `COVERAGE`, and the passenger demand
  penalty, published as `cargo.CargoServicesChanged` v1 when it changes.
- **Settlement:** job `cargo.settlement` settles the last complete game day of each player who has cargo, through
  `cargo.revenue` or `cargo.loss`.
- **HTTP API** of C-e, with the notes in `READY-cargo-api.md`.
- **Wiring:** Gradle, compose, gateway, CI image matrix, local scripts, `.env.example`, README.
- **Docs:** ADR 0044, ARCHITECTURE.md sections 3 and 7, ADR 0019 rows, inventory row 37.

## Pacts

| Pair | State |
|---|---|
| cargo <- network, fleet, world, research, wallet | consumer files committed |
| wallet <- cargo, operations <- cargo | provider methods in `CargoMessagePactProviderTest`, verified against the upstream agent's files |
| web <- cargo | the nine states in `WebHttpPactProviderTest`; the 24 interactions of `feature/cargo-ui` (89a368a) were verified locally, the file itself is not on this branch |

`./gradlew pactConsumerTests` was run twice: the content of `contracts/pacts` did not change (only line endings on
Windows).

## Checks

- `./gradlew build -x integrationTest`: BUILD SUCCESSFUL, all modules, with the upstream branch merged up to `cf71028`.
  The last merge (up to `9807c7c`) brought documentation only.
- After that merge, `:services:cargo-service:build`, `:services:wallet-service:test` and `pactConsumerTests` passed
  again.

## Not verified locally (needs CI)

- `CargoIntegrationTest` (Testcontainers) compiles but has not run. It covers `V1` on a fresh database, every listener
  through real Kafka, and concurrent settlement runs over 30 players. Until it passes, the native SQL, the Hibernate
  schema validation and the row locks are unproven.
- The Docker image, the compose service and the gateway route in a running stack.

## For the integrator

1. `ci.yml`: the health wait still ends at port 8092 (`seq 8080 8092`). Make it 8093, or the e2e job may start before
   cargo is up. The brief allowed me the image matrix only.
2. `ci.yml`: set `CARGO_SETTLEMENT_INTERVAL=PT5S` (or shorter) for the e2e job, as for the payroll. Game days last 30 s
   there, and a day that is missed is skipped for good.
3. Merge `feature/cargo-ui` for `web-cargo-service.json`.

## Deviations

- The prompt mentions ten cargo services; the frozen brief lists six, so six were built.
- `CashFlowSummaryTest` in wallet-service (the upstream agent's area) got one line for the new `CARGO` category. It
  failed after the merge without it.
- All decisions are in `agent-cargo.md`.
