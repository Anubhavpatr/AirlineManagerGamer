# DONE: progression agent (round 9, branch `feature/progression`)

Brief: `docs/next/round-9-brief.md` Part 2 (A, B1–B6) and the round 9 pacts (Part 1). Decision log:
[`agent-progression.md`](agent-progression.md) (D1–D33). Nothing was pushed.

## What was built

| Commit | Content |
|---|---|
| `99102ee` | **B2** banking: `banking.LoanTermsChanged` v1 (repayment, shortening, penalty) through the outbox. |
| `91de9c2` | **B1, B3–B5** operations: `V3` (`spending_level_history`, `flown_aircraft.round_trip_minutes`), `V4` (`loan_charge`, `characteristic_allocation`, `daily_result.loan_charges`); loan-charge replica from `banking.loan.events.v1`; `loanCharges` stored at settlement, `structuralProfit` on both result events and `GET /results`; spending level `PUT /api/operations/spending` with cooldown; `CharacteristicsRule` (six values, demand and extras bonuses); `GET /api/operations/characteristics`; allocation replica from `progression.standing.events.v1`. |
| `1ac17ba` | **A** new `progression-service` (port 8089, schema `progression`, `V1`): `Standing` (14 days, seven-day average, stars, tiers, `StarsChanged`), daily `RankingSnapshot` (job `progression.ranking`, dense positions, one day catch-up) and `RankRecorded` (job `progression.rank-publish`, batches of 25), `CharacteristicPoints` (research grants once, steps of 10, cap 300, `CharacteristicPointsAllocated`), HTTP `standing`, `ranking`, `characteristic-points` GET/POST, replicas `player_name` and `game_clock`. Wiring: settings, root build, compose, `.env.example`, gateway (Java, three ymls, test), CI image matrix, `scripts/local`. |
| `92ea414` | **B6** home-view `V9`: `standing` block (`home_standing`, `home_rank_position`) and `operations.lastSevenDays` (`home_result_day`); unpaid days with the round 9 fields show revenue and costs. |
| `c969036` | Merge of `feature/pact-foundation` (`--no-ff`, no conflicts). |
| `03555ec` | Round 9 pacts (below) and their generated files. |
| `226e15f` | ADR 0030, ADR 0031 (with the loan-extension open point), ARCHITECTURE sections 3, 6 and 7, ADR 0019 job and lock rows, feature inventory (18 and 42 done; 12 and 22 partial; 43–45 deferred), README. |

## Pact pairs (consumer ← provider: interactions)

| Consumer | Provider | Interactions | File |
|---|---|---|---|
| progression | operations | `DailyResultSettled v1`, `…v1: loan charges`, `DailyResultUnpaid v1`, `…v1: day figures` | `progression-service-operations-service.json` |
| progression | world | `GameWorldStarted v1` | `progression-service-world-service.json` |
| progression | player | `PlayerCreated v1`, `PlayerProfileUpdated v1` | `progression-service-player-service.json` |
| progression | research | `ResearchCompleted v1: characteristic points`, `…: no characteristic points` | `progression-service-research-service.json` |
| operations | banking | `LoanDisbursed v1`, `LoanTermsChanged v1`, `LoanRepaid v1`, `LoanDefaulted v1` | `operations-service-banking-service.json` |
| operations | progression | `CharacteristicPointsAllocated v1` | `operations-service-progression-service.json` |
| home-view | progression | `StarsChanged v1`, `…: previousStars null`, `RankRecorded v1`, `…: previousPosition null` | `home-view-service-progression-service.json` |
| home-view | operations | existing `Settled v1`, `Unpaid v1` (without) plus `Settled v1: loan charges` (`structuralProfit`), `Unpaid v1: day figures` (revenue, costs, profit, `structuralProfit`) | `home-view-service-operations-service.json` (changed) |

Provider verifications: `ProgressionMessagePactProviderTest` (new), `OperationsMessagePactProviderTest`,
`BankingMessagePactProviderTest`, `ResearchMessagePactProviderTest` (two methods added); world and
player verify the new pairs with their existing methods. All green locally (progression 5, operations
12, banking 8, research 13, player 8, world 6 interactions).

`./gradlew pactConsumerTests` was run twice: the second run changed no pact content
(`git diff --ignore-cr-at-eol` empty; on Windows pact-jvm writes CRLF, which git normalizes to LF).

## Verified locally

`./gradlew :services:progression-service:build :services:operations-service:build
:services:banking-service:build :services:home-view-service:build :services:gateway-service:build`
and `:services:{research,player,world}-service:test`: BUILD SUCCESSFUL (unit, web-slice, ArchUnit and
pact-provider tests; progression 123, operations 227, banking 109, home-view 165 tests).

## Not verified locally (needs CI)

Docker, Compose and Testcontainers were not run (standing rule). Written for CI:

- `ProgressionIntegrationTest`: standing through Kafka from round 7, 8 and 9 payloads; research points
  and an allocation; two builders and two publishers make one snapshot and one `RankRecorded` per entry;
  migration `V1` and the cursor row.
- `ProgressionUpstreamMigrationTest` (operations `V3`/`V4` on existing rows).
- `HomeViewOperationsIntegrationTest`: `lastSevenDays` and the round 9 unpaid fields; the standing block
  through Kafka (home-view `V9`).
- The `contracts` CI job (drift check) and the full `./gradlew build` of the other services.
- The progression-service Docker image, compose start-up and the gateway route in the e2e smoke test
  (the integrator extends `scripts/e2e-smoke.sh`).

## Deviations, with reasons

- **Home strip applies older days** (D26): an event about a day older than the block's day now returns
  `APPLIED` (it fills `lastSevenDays`) instead of `STALE_EVENT`; the block still shows only the newest
  day. Two existing tests were adjusted. Reason: B6 requires the seven days from both result events,
  which can arrive out of order.
- **Unpaid block profit** (D27): with round 9 fields Home shows the event's `profit` (`revenue − costs`)
  next to `revenue` and `costs`, else `−amount` as before. Reason: the three figures stay consistent.
- **research-service test touched** (D30): two `@PactVerifyProvider` methods, as the progression ←
  research pair cannot be verified otherwise.
- **Merged operations provider test** (D31): it used the round 7 `DailyResultUnpaid` constructor that
  B1 replaced; now passes the round 9 fields.
- **Nullable variants for fields Home does not read** (D32): `previousStars` / `previousPosition`,
  because the brief lists those variants.
- **Ranking stars** (D17) are the stars of the average ending at the snapshot day, not the current ones.
- **`player_name`** uses a conditional upsert instead of the advisory lock planned in the log's plan
  table (same guarantee, one statement; ADR 0019 row says so).
