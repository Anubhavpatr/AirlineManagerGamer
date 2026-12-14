# DONE: Pact foundation and the existing contracts (round 9 Part 1)

Branch `feature/pact-foundation`, not pushed. Contract: `docs/next/round-9-brief.md` Part 1. Design:
[ADR 0033](../adr/0033-pact-contract-testing.md). Decisions: [agent-pact.md](agent-pact.md). How to copy:
[READY-pact-foundation.md](READY-pact-foundation.md), [contracts/README.md](../../contracts/README.md).

## What was built

- `libs/contract-testing` (test-only): `EnvelopePact`, `KafkaRecords`, `WireEnvelopes`, `RecordingPort`,
  `PackagePrivate`, `ContractJson`, `PactDirs`, with unit tests; pact-jvm 4.7.7 (consumer junit5, provider
  junit5, junit5spring), spec V4.
- `libs/outbox` `EventEnvelopes.toJson`, called by `OutboxRelay.toRecord` (the only main-code change; the
  record value is unchanged, `OutboxRelayTest` green, `EventEnvelopesTest` pins the bytes).
- Root `build.gradle.kts`: `pactConsumerTests` per service (except the gateway) and at the root, tag filters,
  `pact.rootDir`, `pact.writer.overwrite=false`, `pact_do_not_track=true`, Kotlin 2.3.21 / coroutines 1.11.0 on
  test classpaths only. Each service: `testImplementation(project(":libs:contract-testing"))`.
- `contracts/pacts` (30 files), `contracts/README.md`, `contracts/.gitattributes` (LF).
- CI job `contracts`; ADR 0033; ARCHITECTURE.md sections 10 and 13.

## Pact pairs (consumer ← provider: interactions)

| Provider | Consumers | Interactions |
|---|---|---|
| auth-service | player | `identity.UserRegistered v1` |
| player-service | wallet, research | `player.PlayerCreated v1` |
| player-service | home-view | `PlayerCreated v1` (+ `: avatarUrl null`), `PlayerProfileUpdated v1` (+ `: avatarUrl null`) |
| world-service (messages) | fleet, operations, banking, research, home-view | `world.GameWorldStarted v1` |
| world-service (HTTP) | network, fleet, operations | airport DXB (200), unknown airport (404), world busy (503) |
| wallet-service | network, fleet | `WalletDebited v1`, `WalletDebitRejected v1` |
| wallet-service | operations, banking, research | + `WalletCredited v1` |
| wallet-service | home-view | `WalletOpened v1`, `WalletCredited v1`, `WalletDebited v1` (balances) |
| network-service | wallet | 6 money requests (`route.open`, `route.refund`, `hub.purchase`, `hub.refund`, `route.audit`, `audit.refund`) |
| fleet-service | wallet | 5 (`aircraft.purchase`, `.check_a`, `.check_d`, `.sale`, `.refund`) |
| operations-service | wallet | 4 (`flight.revenue`, `flight.loss`, `route.study`, `study.refund`) |
| research-service | wallet | 5 (`research.budget`, `.purchase`, `.refund` in R$; `lab.convert` in R$ and in CASH) |
| banking-service | wallet | 4 (`loan.disbursement`, `.installment`, `.repayment`, `.refund`) |
| network-service | fleet | `RouteOpened v1`, `RouteClosed v1` |
| network-service | operations | `RouteOpened v1: with market sizes`, `: without market sizes`, `: hubId null`, `RouteClosed v1` |
| network-service | home-view | `RouteOpened v1`, `RouteClosed v1`, `HubOpened v1` |
| fleet-service | operations | `AircraftAssigned v1: full supply fields`, `: a field missing`, `AircraftUnassigned v1` |
| fleet-service | home-view | `AircraftDeliveryScheduled`, `AircraftDelivered`, `AircraftAssigned`, `AircraftUnassigned`, `AircraftSold` v1 |
| operations-service | home-view | `DailyResultSettled v1`, `DailyResultUnpaid v1` |
| research-service | fleet | `ResearchCompleted v1: aircraft unlock`, `: no aircraft effect`, `: unknown kind` |
| research-service | operations | `: audit discount`, `: simulation discount` |
| research-service | banking | `: bank unlock` |

Provider verifications (all green in `./gradlew build`): auth 1, player 6, world 5 messages + 9 HTTP, wallet 16,
network 15, fleet 13, operations 6, research 11, banking 4.

## Verified locally

- `./gradlew build -x integrationTest`: BUILD SUCCESSFUL (unit, web-slice, ArchUnit, Pact provider tests).
- `./gradlew pactConsumerTests` twice: both green, `git status --porcelain` and `git diff --exit-code` on
  `contracts/pacts` empty after each run (deterministic).
- A deliberately broken provider (BANK_UNLOCK sent for the aircraft interaction) fails verification.

## Not verified locally (needs CI)

- The `contracts` job on Linux (LF files; checked here only through git's normalization on Windows).
- `./gradlew integrationTest` (Docker/Testcontainers not run by rule); nothing in it was changed except that
  `OutboxRelay` now calls `EventEnvelopes.toJson` (covered by the unit tests).

## Deviations, with reasons

- `occurredAt` (and other instants) use an ISO-instant regex instead of `timestamp`: fraction optional (D3).
- Package-private adapters are reached by reflection (`PackagePrivate`) to keep the frozen `contract/pact`
  layout without changing production visibility (D4).
- `@WebMvcTest` provider uses `PactVerificationInvocationContextProvider`, as the junit5spring README requires.
- P-c table differences (HubPurchaseCancelled not consumed by home-view, DailyResultUnpaid amount only, extra
  `hubId null`, etc.): ADR 0033 section "Differences".
- Kotlin override on test classpaths (D1). No ADR 0019 change (no lock site). README ADR index not touched
  (outside ownership): the integrator may add the 0033 line.
