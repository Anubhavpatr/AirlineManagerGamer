# Brief: round 9: Pact contracts between the services; stars, characteristics, spending level, ranking

> Status: **brief, not implemented.** Frozen contract for round 9; the integrator checks the merged
> code against it. It replaces the progression brief that was planned for round 8 (this file's
> earlier content, moved here by the round 8 integrator) and `docs/next/progression-brief.md` where
> they differ.
>
> Read first: `ARCHITECTURE.md` (sections 3, 5, 6, 7, 10, 12, 13), ADR 0017 and 0023 (operations),
> 0018 and 0019 (outbox, coordination), 0024 (frontend operations), 0025 (cash flow), 0026 to 0029
> (round 8: research, banking, upstream unlocks and discounts, frontend), and
> `docs/next/round-8-research-loans-brief.md`.

## Frozen numbers (read this table first)

| Item | Value |
|---|---|
| ADR progression context | **0030** (`0030-progression-context.md`), progression agent |
| ADR operations and Home changes (spending level, characteristics, loan charges, structural profit) | **0031** (`0031-progression-upstream.md`), progression agent |
| ADR frontend progression | **0032** (`0032-frontend-progression.md`), frontend agent |
| ADR Pact contract testing | **0033** (`0033-pact-contract-testing.md`), Pact agent |
| progression-service | port **8089**, schema `progression`, gateway `/api/progression/**`, `V1__create_progression.sql` |
| operations migrations | `V3__spending_level_and_round_trips.sql` (V2 is round 8's study discounts), `V4__loan_charges_and_characteristic_points.sql` |
| home-view migration | `V9__home_standing_and_result_days.sql` |
| banking, research, fleet, world, network, wallet, player migrations | none |
| new topic | `progression.standing.events.v1`, key `playerId` |
| new events | `progression.StarsChanged` v1, `progression.RankRecorded` v1, `progression.CharacteristicPointsAllocated` v1, `banking.LoanTermsChanged` v1 |
| changed events (additive) | `operations.DailyResultSettled` v1 and `operations.DailyResultUnpaid` v1 gain `loanCharges`, `structuralProfit`; `DailyResultUnpaid` also gains `profit`, `revenue`, `costs` |
| pact files | `contracts/pacts/<consumer>-<provider>.json`, participant names = Gradle project names (`fleet-service`, ...) |
| shared test module | `libs/contract-testing` (test-only library) |
| pact-jvm | `au.com.dius.pact.consumer:junit5`, `au.com.dius.pact.provider:junit5`, `au.com.dius.pact.provider:junit5spring`, all **4.7.7** (latest on Maven Central on 2026-12-14) |
| pact specification | **V4** for every pact |

---

# Part 1. Pact foundation (Pact agent, ADR 0033)

## Why

Every round so far broke at least one producer/consumer pair that compiled and passed its own tests
(round 7: Home's `revenue` and `costs` were `null` on an unpaid day; round 8: the loan zod schema
guessed three field names). The integrator found these by comparing records by hand. From round 9 on
the contract between two services is a **consumer-driven contract**: the consumer writes what it
needs as a pact, the provider proves that its real code produces it, and CI fails when either side
drifts.

## What we take from Pact's documentation (docs.pact.io, pact-jvm README, read 2026-12-14)

- A **message pact** describes the minimal message a consumer needs. The consumer test feeds the
  example to the consumer's message handler; the provider test calls the function that builds the
  message (not the Kafka adapter). Pact does not test Kafka itself.
- Pact has **no optional or "or null" matcher**, on purpose: if a field may be absent or null, write
  one interaction per variant (for example "with a value" and "with null"), each verified by the
  provider. Fields the consumer does not read are simply left out: a provider may always send more.
- Arrays: use a minimum length of 1 (`minArrayLike`, `eachLike`) or an explicit empty array, never
  "0 or more".
- JUnit 5 consumer: `@PactConsumerTest` (or `@ExtendWith(PactConsumerTestExt.class)`), `@Pact`
  methods returning `V4Pact`, `@PactTestFor(providerName, providerType = ProviderType.ASYNCH,
  pactVersion = PactSpecVersion.V4)` for messages (builder `MessagePactBuilder`, test parameter
  `V4Interaction.AsynchronousMessage`), `MockServer` parameter for HTTP. Without `pactVersion` the
  default is V3, so it is always set.
- JUnit 5 provider: `@Provider("<name>")`, `@PactFolder("<dir>")`, `@TestTemplate` with
  `PactVerificationInvocationContextProvider` (or `PactVerificationSpringProvider`),
  `context.verifyInteraction()`; `MessageTestTarget` with `@PactVerifyProvider("<description>")`
  methods returning `String` or `MessageAndMetadata`; `HttpTestTarget` / `MockMvcTestTarget`;
  `@State` for provider states; `@PactFilter` with `InteractionFilter.ByInteractionType` to split
  message and HTTP interactions.
- Pact files go to `build/pacts` with Gradle unless the system property `pact.rootDir` says otherwise;
  by default a file is **merged** with an existing one (`pact.writer.overwrite` = `true` replaces it);
  `pact_do_not_track=true` turns off the usage analytics call.
- Sharing pact files without a broker (committing them) is a documented option; the broker is
  "recommended for serious use" because it adds versioning, verification results and the
  `can-i-deploy` matrix. **can-i-deploy needs a broker** (OSS Pact Broker or PactFlow). We start
  file-based and keep the broker as a later option (see "Later").
- pact-js: `@pact-foundation/pact` 17.1.4 (Node >= 22; our CI uses Node 24), `PactV4`, `MatchersV3`,
  option `dir` for the output folder. The docs show Jest and Mocha; pact-js' own repo uses Vitest.

## P-a. Layout (frozen)

```
contracts/
  pacts/
    <consumer>-<provider>.json      # V4 pact, written by the consumer's tests, committed
  README.md                          # this layout, the commands, the naming rules
libs/contract-testing/               # test-only helpers (P-b)
```

- **Participant names** are the Gradle project names: `world-service`, `fleet-service`, ... (the
  frontend later: `web`). One file per pair; a V4 file may hold message and HTTP interactions.
- **Generation.** Each service's consumer pact tests run with
  `systemProperty("pact.rootDir", rootProject.file("contracts/pacts"))`,
  `systemProperty("pact.writer.overwrite", "false")` (merge interactions of several test classes)
  and `systemProperty("pact_do_not_track", "true")`. The Gradle task `pactConsumerTests` of a service
  **first deletes** `contracts/pacts/<this-service>-*.json`, then runs the tests tagged `pact-consumer`,
  so a run always regenerates the module's files from scratch and a removed interaction disappears.
  Root task `pactConsumerTests` runs all of them. Consumer tests are tagged `pact-consumer` and are
  **excluded** from `test` (they write into the source tree); provider tests are tagged
  `pact-provider` and **run in `test`** (they only read).
- **Deterministic files.** Every matcher has an explicit example (`stringType("playerId", "…")`,
  `uuid("eventId", "…")`, `timestamp`/`date` with a fixed example): no random generator, no current
  time, so a regeneration on an unchanged consumer gives byte-identical files.
- **Verification.** A provider test reads `@PactFolder("../../contracts/pacts")` (working directory
  = the module directory) and `@Provider("<this-service>")`; it fails when no pact names it (no
  `@IgnoreNoPactsToVerify`) once a consumer exists.
- **CI drift check** (new job `contracts` in `ci.yml`, needs `backend`):
  ```
  ./gradlew pactConsumerTests --console=plain
  git status --porcelain -- contracts/pacts     # must print nothing
  git diff --exit-code -- contracts/pacts       # must exit 0
  ```
  A consumer change that is not committed together with its regenerated pact fails CI; the provider
  side is verified by `./gradlew build` (tagged `pact-provider` tests run in `test`). Nothing is
  published anywhere.

## P-b. Shared test-support module: **yes**, `libs/contract-testing`

Decision: create it, because without it every one of 11 services would copy the same three things,
and a copied envelope builder is exactly the kind of drift Pact is meant to catch.

- `EnvelopePact` builds the `PactDslJsonBody` of our wire envelope (`eventId` uuid, `eventType`
  exact, `eventVersion` exact, `aggregateType`, `aggregateId`, `occurredAt` timestamp, `producer`,
  `payload` = the consumer's body) and the message metadata `{ "topic": <exact>, "key": <type> }`.
- `WireEnvelopes` turns an `OutboxMessage` into the exact Kafka record value. For this the Pact agent
  moves the body of `OutboxRelay.toRecord` into a public static method in `libs/outbox`
  (`EventEnvelopes.toJson(OutboxMessage-like row, producer, ObjectMapper)`) that the relay itself
  calls: one serialization path for production and for provider tests. This is the only main-code
  change of the Pact agent.
- `KafkaRecords.of(topic, key, value)` builds the `ConsumerRecord<String, String>` a listener takes.
- `PactDirs` (the `contracts/pacts` root for `@PactFolder` and the Gradle property).
- Dependencies `api` (test scope for services): pact consumer `junit5`, provider `junit5` and
  `junit5spring` 4.7.7, `libs:outbox`. Services add one line: `testImplementation(project(":libs:contract-testing"))`.
- **Known risk to check first:** pact-jvm is written in Kotlin; the Spring Boot 3.3.4 BOM manages the
  Kotlin version. If pact 4.7.7 needs a newer `kotlin-stdlib` than the BOM picks, override it for the
  test runtime only and record it in ADR 0033 (do not upgrade Spring Boot in this round).

## P-c. Message pacts for every consumed event (frozen list)

Consumer test (`src/test/java/com/airlinemanager/<ctx>/contract/pact/<Provider>EventsPactTest.java`,
tag `pact-consumer`): one `@Pact` method per interaction; the content is the full envelope (P-b) with
only the payload fields the consumer reads; the test passes the example's bytes as
`KafkaRecords.of(...)` to the **real listener** (same package as the package-private listener, or
through its public entry point) with a fake input port, and asserts the fact/command the listener
built (ids, amounts, the interpretation of nulls). Provider test
(`.../contract/pact/<Self>MessagePactProviderTest.java`, tag `pact-provider`): for each description
a `@PactVerifyProvider` method builds the **real domain event**, maps it with the service's real
`OutboxDomainEventPublisher` mapping and `WireEnvelopes`, and returns it with its topic and key.

**Descriptions** (the shared vocabulary between both sides): `"<eventType> v<n>"` plus, for a
variant, `": <variant>"`, e.g. `"research.ResearchCompleted v1: aircraft unlock"`.
**Nullable fields:** a matcher for the value in one interaction and a second interaction
`": <field> null"` with `nullValue`; only for fields the consumer reads and the provider really sends
as null.

| Provider | Consumer | Events (interactions; variants in brackets) |
|---|---|---|
| auth-service | player-service | `identity.UserRegistered` |
| player-service | wallet-service | `player.PlayerCreated` |
| player-service | research-service | `player.PlayerCreated` |
| player-service | home-view-service | `player.PlayerCreated`, `player.PlayerProfileUpdated` |
| world-service | fleet, operations, banking, research, home-view (each its own file) | `world.GameWorldStarted` |
| wallet-service | network, fleet, operations, banking, research (each) | `wallet.WalletDebited`, `wallet.WalletDebitRejected`, `wallet.WalletCredited` (only those the consumer handles) |
| wallet-service | home-view-service | `wallet.WalletOpened`, `wallet.WalletCredited`, `wallet.WalletDebited` |
| network, fleet, operations, research, banking (each) | wallet-service | `wallet.DebitRequested`, `wallet.CreditRequested` (one interaction per reason the provider sends, e.g. `research.budget`, `lab.convert` in CASH and in R$) |
| network-service | fleet, operations, home-view (each) | `network.RouteOpened` [with market sizes; without, for operations], `network.RouteClosed` |
| network-service | home-view-service | `network.HubOpened`, `network.HubPurchaseCancelled` |
| fleet-service | operations-service | `fleet.AircraftAssigned` [full supply fields; a field missing → no segment], `fleet.AircraftUnassigned` |
| fleet-service | home-view-service | `fleet.AircraftDeliveryScheduled`, `fleet.AircraftDelivered`, `fleet.AircraftAssigned`, `fleet.AircraftUnassigned`, `fleet.AircraftSold` |
| operations-service | home-view-service | `operations.DailyResultSettled`, `operations.DailyResultUnpaid` [revenue and costs null] |
| research-service | fleet-service | `research.ResearchCompleted` [aircraft unlock; no aircraft effect; unknown kind] |
| research-service | operations-service | `research.ResearchCompleted` [audit discount; simulation discount] |
| research-service | banking-service | `research.ResearchCompleted` [bank unlock] |
| banking-service | – | loan events have no consumer before round 9; the progression agent adds them (Part 2) |

The Pact agent confirms the list against the code (`@KafkaListener` classes and their `HANDLED`
sets) and records any difference in ADR 0033; it does not change listener behaviour. If a pact
reveals a real mismatch it writes the smallest fix as its own `fix:` commit and logs it.

## P-d. HTTP pacts

1. **Now (Pact agent):** the synchronous calls between services, all to World:
   - `network-service` → `world-service`: `WorldAirportCatalogue` (airport lookups used by routes,
     hubs and audits);
   - `fleet-service` → `world-service`: `WorldRunwayCategories`;
   - `operations-service` → `world-service`: `WorldAirportCatalogue` (audits).

   Consumer test: the real adapter class (its `RestClient`) pointed at the Pact `MockServer`, one
   interaction per call shape and per error the adapter handles (404, 5xx where it maps them).
   Provider test in world-service: `@WebMvcTest` of the controllers with `MockMvcTestTarget`, `@State`
   methods stubbing the query ports, so it runs in `./gradlew build` without Docker. Message and HTTP
   interactions of world-service are verified by two classes split with `@PactFilter`
   (`InteractionFilter.ByInteractionType`).
   The gateway gets **no** pact: it forwards bytes, and `ProxyControllerTest` already pins that.
2. **Later (round 10, separate task, frontend agent):** the frontend api modules as consumer `web`
   with pact-js V4 (`PactV4`, `dir` = `contracts/pacts`), one file `web-<service>.json` per backend
   service, verified in each service's web slice (`MockMvcTestTarget`, JWT stubbed). The zod schemas
   stay; the pact examples are parsed by them in the same test. Until then the frontend is checked
   with zod schema tests plus the integrator's field-by-field check.

## P-e. The rule for every round from now on

- Every **new or changed** event or service-to-service HTTP endpoint ships, **in the same round and
  the same branch**, with the consumer pact(s) and the provider verification. A consumer that starts
  reading a field adds it to its pact; a provider that removes or renames a field fails its own build.
- The integrator checks the committed pact files and the green `contracts` job instead of comparing
  records by hand. Frontend ↔ backend joins this rule when P-d.2 lands.
- An additive optional field that no consumer reads needs no pact change.

## P-f. Migration plan for the existing hand-written contract tests

- **Round 9 deletes nothing.** Existing tests (`OutboxDomainEventPublisherTest` per service,
  `ResearchEventsListenerTest`, `ListenersTest`, the consumer tests with copied producer JSON, web
  slices) stay as they are.
- From round 10 on, a hand-written contract test may be removed only in a commit whose message names
  the pact interaction(s) that replace it, and only when every variant it covers is a pact
  interaction. Domain and web-slice tests are not contract tests and stay.

## P-g. Later options (not in round 9)

A Pact Broker (OSS, in compose) or PactFlow for versioned pacts, published verification results and
`can-i-deploy` before a deploy; pending and WIP pacts. Recorded in ADR 0033 as the next step once
services are deployed separately.

---

# Part 2. Progression: stars, characteristics, spending level, ranking

## Why

Every game day settles a result, research and loans exist, but nothing says how well an airline does
over time or against others, and nothing rewards one way of flying over another. Round 9 adds:
**stars** and a **ranking** from the structural profit (now including loan charges), **passenger
characteristics** that change demand, the **spending level**, the research **bonus points** as
characteristic points, and Home and two screens to show them.

## Sources (re-read in depth on 2026-12-14)

Playrion's *Airlines Manager* Help Center (English), URL form
`https://help.airlines-manager.com/knowledge-base/<slug>/?lang=en`. All six pages loaded (HTTP 200);
no page failed this time. Everything below is our own wording; no text, numbers, names or visuals
are copied.

| Page | What we took (our words) |
|---|---|
| `stars-characteristics` | Stars follow the 7-day average structural profit and are lost when it falls; no star count or thresholds given. Seven passenger characteristics: entertainment (long and medium haul), price attractiveness (short and medium haul), punctuality (economy and business), safety (business and first), comfort (luxury airlines), ancillary revenue (low-cost airlines), each 0..1000, plus the expenses scale −500..+500 that lowers or raises per-flight costs. Values come from services, some research and some objectives. Two cargo characteristics exist, separate from the passenger ones. No bonus sizes. |
| `general-ranking` | Ordered by the 7-day average structural profit, refreshed daily at midnight; columns rank, airline, airline value, the average, stars; a filter by three star categories (we use our own names). |
| `information-boards` | Home shows the previous day's finances, the ranking trend over 7 days and the results (profit and structural profit) over 7 days; a loans widget is a paid extra (not used). |
| `how-does-my-accounting-work` | The structural profit is the previous day's revenue minus payroll and maintenance minus one seventh of each weekly charge, **including one seventh of the weekly loan repayments**. Repayments are debited weekly. |
| `cash-flow` | A short statement of recent money movements (examples: salaries, taxes, flights, research dollars). Loans are not named either way. |
| `886` (banks) | Repayments weigh on the structural profit (a shorter term weighs more). The page describes **extending** a loan in one-week steps without lowering the rate; round 8 built **shortening** (see "Open point" below). |

Each rule is marked **(source)** or **(ours)**; where the source gives no number the number is ours.

**Open point carried from round 8:** the source describes extending a loan's term, our round 8
built shortening. Not changed in round 9; recorded in ADR 0031 and the feature inventory as a
decision for round 10 (offer extend, keep or drop shorten).

## Rules for all new code (acceptance criteria)

- **R1** coordination only in the database: `PESSIMISTIC_WRITE` on aggregates you change, `FOR UPDATE
  SKIP LOCKED` for work claims, advisory **xact** locks for first inserts; never `synchronized`, Java
  locks, in-memory shared state, `@Version`, session advisory locks.
- **R2** no network call inside a transaction (this round adds no synchronous remote port).
- **R3** events and wallet commands only through the outbox (`DomainEventPublisher`); never
  `KafkaTemplate` in application or web code; listeners use the existing error handler (5 attempts,
  then DLT) and the inbox; every retry bounded.
- **R4** each mini transaction does one thing; multi-lock classes document their lock order; every new
  lock site and job gets a row in ADR 0019.
- **Job leases:** every job takes a `JobLeases` lease, claims with `FOR UPDATE SKIP LOCKED` (<= 25),
  re-checks in the domain, releases in `finally`, registers with `JobSchedules.jitteredInitialDelay`;
  no bare `@Scheduled`.
- **Outbox-only publishing** for events and wallet commands.
- **Frontend:** zod for every response (`z.infer`, additive fields `.optional()`), React Query with
  `<feature>Keys`, polling only through `usePollUntilSettled`, rules in plain tested functions, tests on
  `shared/testing/render.tsx`.
- **New contracts have pacts (Part 1, P-e):** every new or changed event in this round ships with its
  consumer pact and provider verification in the same branch.
- New migrations use the frozen numbers; never edit an applied one. Every event goes into
  ARCHITECTURE.md section 7.

## A. Progression service (progression agent, ADR 0030)

| Item | Value |
|---|---|
| Service | `services/progression-service`, package `com.airlinemanager.progression`, port 8089, schema `progression` |
| Owns topic | `progression.standing.events.v1`, key `playerId` |
| Consumes (group `progression-service`) | `operations.result.events.v1` (`DailyResultSettled`, `DailyResultUnpaid`), `world.world.events.v1` (`GameWorldStarted`), `player.player.events.v1` (`PlayerCreated`, `PlayerProfileUpdated`: display names), `research.research.events.v1` (`ResearchCompleted`: `CHARACTERISTIC_POINTS` effects) |

### Stars, average, ranking

- **(source)** Stars follow the 7-day average of the structural profit and are lost when it falls.
  **(ours)**:
  - The **structural profit** of a game day is Operations' new `structuralProfit` (section B):
    `revenue − costs − loanCharges`. For an event without it (round 7 and 8 events) progression uses
    `profit`, and for a `DailyResultUnpaid` without `profit`, `−amount`.
  - **Seven-day average** ending at `X` = `floorDiv(Σ structuralProfit of X−6..X, 7)`; a missing day
    counts 0; derived, never stored. The current average ends at the newest stored day.
  - **Stars** = highest level whose threshold is <= the current average, else 0; thresholds in CASH
    per day: 1: 5,000; 2: 20,000; 3: 50,000; 4: 100,000; 5: 200,000; 6: 400,000; 7: 750,000;
    8: 1,250,000; 9: 2,000,000; 10: 3,000,000 (`app.progression.star-thresholds`). No hysteresis.
- **(source)** three star categories for the ranking filter. **(ours)** tiers `NONE` (0), `REGIONAL`
  (1–3), `CONTINENTAL` (4–6), `GLOBAL` (7–10).
- **(source)** ranking by the 7-day average, refreshed at midnight. **(ours)** after each game
  midnight the ranking job builds one snapshot for the day `D` that ended: every player with a stored
  day in `D−13..D`, by the average ending at `D`, highest first; ties: more stars, earlier first stored
  day, `playerId`; dense positions; at most one day caught up (older days skipped and logged). No
  airline value column (deferred). The name shown is the display name.
- `Standing.recordDay(gameDay, structuralProfit)`: idempotent per day (the newer event for a day wins
  only if it carries `structuralProfit` and the stored one did not), ignores days older than the
  14-day window, keeps 14 days, recomputes stars, publishes `StarsChanged` on the first recorded day
  and on every level change.

### Characteristic points from research (ours)

- **(source)** characteristic values come partly from research. **(ours)** each `ResearchCompleted`
  `CHARACTERISTIC_POINTS` effect (value = points granted, 50 × level for the `GEN-BONUS-n` items)
  adds to the player's **unallocated pool** once (inbox by `eventId`, and unique `(player_id,
  research_id)` in `characteristic_grant`, so a research never pays twice).
- `POST /api/progression/characteristic-points { characteristic, points }` moves points from the pool
  to one passenger characteristic (`VALUE_FOR_MONEY`, `COMFORT`, `RELIABILITY`, `ONBOARD_EXPERIENCE`,
  `EXTRAS`; not `SAFETY`), in steps of 10, at most **300** allocated per characteristic; final (no
  take-back). It publishes `progression.CharacteristicPointsAllocated` with the characteristic's new
  **total**. Errors: `progression.points_unavailable` 409, `progression.characteristic_cap` 409,
  `progression.invalid_points` 400, `progression.invalid_characteristic` 400.
- Aggregate `CharacteristicPoints(playerId)`: `PESSIMISTIC_WRITE`; first insert under advisory xact
  lock `progression.points:<playerId>`.

### Storage (`V1__create_progression.sql`)

`standing`, `standing_day` (<= 14 per player), `ranking_cursor` (one row), `ranking_snapshot`,
`ranking_entry` (with `published`), `player_name` replica, `characteristic_points(player_id PK,
unallocated, allocated per characteristic)`, `characteristic_grant(player_id, research_id, points,
PK both)`, `game_clock`, `outbox_event` with the relay columns, `processed_event`, `job_lease`.
`Standing` first insert under advisory xact lock `progression.standing:<playerId>`.

### Jobs

| Job (lease) | Interval | Claim |
|---|---|---|
| `progression.ranking` | 30 s (`app.progression.ranking-interval`) | `ranking_cursor` `FOR UPDATE SKIP LOCKED`; one mini transaction inserts the snapshot (PK `game_day` backstop) and its entries and advances the cursor |
| `progression.rank-publish` | 5 s | `ranking_entry` `published = false`, `SKIP LOCKED LIMIT 25`; per batch one mini transaction writes `RankRecorded` and sets `published` |

### Events (frozen, `progression.standing.events.v1`, key `playerId`)

| Event | Payload v1 |
|---|---|
| `progression.StarsChanged` | `playerId`, `gameDay` (ISO date), `stars` (0..10), `previousStars` (int, `null` on the first day), `tier`, `sevenDayAverage` (long) |
| `progression.RankRecorded` | `playerId`, `gameDay`, `position` (>= 1), `previousPosition` (int, `null` when unranked the day before), `players`, `sevenDayAverage`, `stars`, `tier` |
| `progression.CharacteristicPointsAllocated` | `playerId`, `characteristic`, `points` (this allocation), `total` (allocated to that characteristic now), `unallocated`, `allocatedAt` (ISO instant) |

### HTTP API (frozen; player from the JWT only)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/progression/standing` | `{ stars, tier, sevenDayAverage, gameDay, days: [{ gameDay, structuralProfit, recorded }], next: { stars, threshold } \| null }`; `days` = exactly 7 ending at `gameDay`, oldest first, missing day `structuralProfit 0, recorded false`; before the first result `200` with `stars 0, tier "NONE", sevenDayAverage 0, gameDay null, days [], next { stars: 1, threshold: 5000 }` |
| `GET` | `/api/progression/ranking?tier=&page=` | `{ gameDay, players, page, pageSize: 50, entries: [{ position, playerId, displayName, sevenDayAverage, stars, tier }], me: {…same…} \| null }`; `page` from 0; errors `progression.invalid_tier` 400, `progression.invalid_page` 400; before the first snapshot `gameDay null, entries []` |
| `GET` | `/api/progression/characteristic-points` | `{ unallocated, allocated: { VALUE_FOR_MONEY, COMFORT, RELIABILITY, ONBOARD_EXPERIENCE, EXTRAS }, capPerCharacteristic: 300, step: 10 }` |
| `POST` | `/api/progression/characteristic-points` `{ characteristic, points }` | `200` with the `GET` body; errors above |

`displayName` is the only data shown about another player.

## B. Upstream: Operations, Banking, Home (progression agent, ADR 0031)

**(ours) Ownership.** Operations owns the characteristics (all inputs and effects are Operations
data) and the structural profit (it already owns the daily result). Progression owns stars, ranking
and the points pool.

### B1. Loan charges in the structural profit (Operations, `V4`)

- **(source)** one seventh of the weekly loan repayments counts against each day's structural profit.
- **(ours)** Operations consumes `banking.loan.events.v1` (group `operations-service`) into a replica
  `loan_charge(loan_id PK, player_id, weekly_payment, status, changed_at)`:
  `LoanDisbursed` → `ACTIVE` with its `weeklyPayment`; `LoanTermsChanged` (new, B2) → new
  `weeklyPayment` when `changedAt` is newer; `LoanRepaid` → `CLOSED`; `LoanDefaulted` → `DEFAULTED`
  (still charged: the debt is still repaid); `LoanInstallmentPaid` / `Missed` are not needed.
  Insert `ON CONFLICT DO NOTHING`, update under `PESSIMISTIC_WRITE`.
- When a day is settled, `loanCharges = floorDiv(Σ weeklyPayment of the player's ACTIVE and DEFAULTED
  loans, 7)` read in the settlement transaction and **stored on the daily result** (a recomputation
  reads the stored value). `structuralProfit = revenue − costs − loanCharges`.
- **Money:** nothing changes. The wallet settlement still moves `profit` (`revenue − costs`, carried
  losses as in round 7); the installment itself is already debited weekly by banking. `loanCharges` is
  accounting only.
- `DailyResultSettled` and `DailyResultUnpaid` gain additive `loanCharges` (long) and
  `structuralProfit` (long); `DailyResultUnpaid` also gains `profit`, `revenue`, `costs`. `profit`
  keeps its round 7 meaning (versioning rule: no meaning change in v1).

### B2. Banking: `banking.LoanTermsChanged` v1 (new event, no migration)

Published whenever a loan's `weeklyPayment` changes after disbursement: a repayment paid, a
shortening, a penalty that recomputes the payment. Payload: `loanId`, `playerId`, `weeklyPayment`,
`weeksLeft`, `remaining`, `reason` (`REPAYMENT` \| `SHORTEN` \| `PENALTY`), `changedAt` (ISO instant).
Through banking's outbox, topic `banking.loan.events.v1`, key `playerId`.

### B3. Spending level (Operations, `V3`)

- **(source)** an expenses scale −500..+500 centred on zero lowers or raises per-flight costs.
  **(ours)** `spendingLevel` int −500..+500, start 0, `PUT /api/operations/spending { level }`, applies
  from the next game day, stored in `spending_level_history(player_id, effective_from_game_day, level)`
  (PK both); cooldown one game day (`operations.spending_change_cooldown` 409 with `changeableAt`),
  `operations.spending_out_of_range` 400; free. Every cost of the day (flight hours, departure fees,
  handling) × `(10,000 + level) / 10,000` on the exact sum before the round 7 rounding (half down).
  First row under advisory xact lock `operations.spending:<playerId>`, later changes lock the newest
  row `PESSIMISTIC_WRITE`.
- `V3` also adds nullable `flown_aircraft.round_trip_minutes`, filled from `AircraftAssigned.roundTripMinutes`.

### B4. Passenger characteristics (derived per game day)

**(source)** seven characteristics including the expenses scale, each valued by a route type or a
class, 0..1000. **(ours)** pure function `CharacteristicsRule` of one game day's flown segments, the
fares valid at the start of the day, the spending level `L` that day, and the **allocated research
points** `A[c]` (replica of `CharacteristicPointsAllocated`, `V4` table
`characteristic_allocation(player_id, characteristic, total, allocated_at)`, larger total wins).
Values clamped 0..1000, rounded half up; with no flight that day the base is 500 (plus `A[c]`).

| Characteristic | Formula (ours) | Bonus (ours, `app.operations.characteristics.*`) |
|---|---|---|
| `VALUE_FOR_MONEY` | `1000 × (1.5 − R) + A`; `R` = seat-weighted mean of `fare / referenceFare` | economy demand on routes < 3,000 km: ±8 % |
| `COMFORT` | `2000 × P + L / 2 + A`; `P = (2 × business + 3 × first) / cabinUnits` | business and first demand: ±10 % |
| `RELIABILITY` | `1000 × (1 − U) / 0.4 + L / 2 + A`; `U` = mean utilisation `min(1, departuresPerWeek × roundTripMinutes / 10,080)`, `U = 0.8` without a round trip | economy and business demand: ±5 % |
| `ONBOARD_EXPERIENCE` | `500 + L + A` | all classes on routes >= 3,000 km: ±8 % |
| `EXTRAS` | `1000 × E − 500 − L + A`; `E` = economy share of seats | extra revenue per carried passenger and leg, 0 at 500 to 4 CASH at 1000; nothing below 500 |
| `SAFETY` | 500 | none in round 9 |

Bonus shape: linear, 0 at 500, `+max` at 1000, `−max` at 0; demand bonuses for a class and route sum in
basis points; weekly base demand becomes `floor(base × (10,000 + bp) / 10,000)` before the fare curve
(unchanged; the round 7 property test "revenue peaks at the reference fare" must still pass).

### B5. Operations API (player from the JWT)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/operations/characteristics` | `{ gameDay, spendingLevel, spendingChangeableAt, values: { VALUE_FOR_MONEY, COMFORT, RELIABILITY, ONBOARD_EXPERIENCE, EXTRAS, SAFETY }, researchPoints: { …the five allocated totals… }, bonuses: { economyShortHaulPercent, premiumPercent, economyBusinessPercent, longHaulPercent, extrasPerPassenger, costPercent } }` (percentages up to 2 decimals, negative for a malus) |
| `PUT` | `/api/operations/spending` `{ level }` | `200` with the characteristics body; errors above |
| `GET` | `/api/operations/results?days=` | each day gains `loanCharges` and `structuralProfit` (additive) |

### B6. Home (`V9`)

`GET /api/home/me` gains (additive, all nullable):
- `"standing": { stars, tier, sevenDayAverage, gameDay, position, players, positions: [{ gameDay, position }] }`
  from `StarsChanged` and `RankRecorded`; `position` and `players` `null` until the first
  `RankRecorded`; the block `null` until the first progression event;
- in the `operations` block `"lastSevenDays": [{ gameDay, profit, structuralProfit }]`, oldest first,
  from both result events (`structuralProfit` `null` for older events; an unpaid day without `profit`
  uses `−amount`); an unpaid day with the additive fields now fills `revenue` and `costs`.

## C. Frontend (frontend agent, ADR 0032)

- **Home:** stars and tier badge ("no stars yet"), a 7-day strip of the structural profit (bars) with
  the flown profit as a marker, the ranking position with its 7-day trend; every field optional and
  `null`-tolerant.
- **`/standing`** (`features/progression`): stars, the 7 days behind the average, the next threshold;
  ranking table with tier filter and pages of 50, own row highlighted and pinned when off the page;
  the **research points** panel: unallocated pool, the five characteristics with their allocated
  totals and cap, an allocate control (steps of 10, confirm dialog: final), errors mapped to words.
- **`/operations` characteristics panel:** six values with the bonus in words, the research points
  share of each value, the spending control −500..+500 with the cooldown in game time ("applies from
  the next game day"); value colour rule and wording as plain tested functions.
- **Results:** the operations results show `loanCharges` and `structuralProfit` when present.
- **Keys:** `progressionKeys`; operations keys gain `characteristics`; a spending change invalidates
  characteristics and route markets; an allocation invalidates the points, the characteristics and
  Home. Routes and the dock link in `paths.ts` and `App.tsx`.
- No pact-js this round (Part 1, P-d.2 is round 10).

## Ownership (disjoint; at most three builders plus the integrator)

| Agent | Branch | Owns |
|---|---|---|
| **Pact agent** | `feature/pact-foundation` | `contracts/**`; `libs/contract-testing/**` and its line in `settings.gradle.kts` and the root `build.gradle.kts`; the `EventEnvelopes` extraction in `libs/outbox` (and `OutboxRelay` calling it); the Pact lines and `pactConsumerTests` task in the root build and each service's `build.gradle.kts` (test dependencies only); every `src/test/java/**/contract/pact/**` file for the **existing** contracts of P-c and P-d.1; the CI job `contracts`; ADR 0033; ARCHITECTURE.md section 10 (testing strategy) and section 13 (the pact rule for agents); `docs/decisions/agent-pact.md`, `DONE-pact.md`. |
| **Progression agent** | `feature/progression` | `services/progression-service/**` and its wiring (settings, root build list, compose, gateway Java and three ymls, CI image matrix, `scripts/local`, `.env.example`, README); `services/operations-service/src/main/**` and its non-pact tests (`V3`, `V4`, B1, B3–B5); `services/banking-service/src/main/**` for `LoanTermsChanged` (B2); `services/home-view-service/src/main/**` and its non-pact tests (`V9`, B6); the **pacts of every new or changed contract of this round** (progression ← operations, research, player, world; operations ← banking, progression; home-view ← progression and the changed operations events; wallet unchanged) in the `contract/pact` packages, using `libs/contract-testing`; ADR 0030 and 0031; ARCHITECTURE.md sections 3 and 7 rows, section 6 Home contract; ADR 0019 rows. |
| **Frontend agent** | `feature/progression-ui` | `frontend/web/**` only; ADR 0032; ARCHITECTURE.md section 6 frontend tree. |

**Order.** The Pact agent commits the foundation first (module, Gradle task, envelope helper, one
working consumer/provider pair: research → fleet) and then writes
`docs/decisions/READY-pact-foundation.md` on its branch. The progression agent builds its main code
from `main` and merges `feature/pact-foundation` into its branch once that file exists, before
writing its pact tests. The integrator merges Pact first, then progression, then the UI, and runs
nothing: CI's `contracts` job is the drift check. Expected conflicts: `build.gradle.kts` dependency
lists and the ADR 0019 tables (keep both sides).

Each agent writes `docs/decisions/agent-<name>.md` and `docs/decisions/DONE-<name>.md` with a
"not verified locally" list.

## Tests CI must run

- **Pact:** `./gradlew pactConsumerTests` leaves `contracts/pacts` unchanged; every provider's
  `pact-provider` tests green in `./gradlew build`; at least the pairs of P-c and P-d.1 exist.
- **Domain:** stars at and under each threshold and going down; the average with missing days and a
  negative average; ranking ties and dense positions; the 14-day window; the points pool (once per
  research, steps, cap, no take-back); each characteristic at its bounds and clamps with `A`; each
  bonus at 0, 500, 1000; the cost multiplier and rounding; the revenue peak property; the spending
  cooldown; `loanCharges` rounding and statuses; `structuralProfit`.
- **Application with fakes:** a week of results → stars and `StarsChanged`; unpaid days with and
  without the additive fields; the ranking once per day, one day of catch-up; `RankRecorded` batches;
  a loan disbursed, repaid in part (`LoanTermsChanged`), closed → the daily charge follows; a settled
  day stores its `loanCharges`; an allocation reaches the characteristics.
- **Testcontainers:** two ranking jobs build each snapshot once and publish each entry once; standing
  through Kafka from round 7, 8 and 9 operations payloads; operations `V3`/`V4` on existing rows;
  Home `V9` blocks through Kafka.
- **ArchUnit:** the three round 5 rule classes in progression-service.
- **Frontend:** schema tests (valid, invalid, `null` and absent variants), stars badge, tier filter
  and paging, pinned own row, the allocate control, spending bounds and cooldown, value colour rule,
  the 7-day strip.
- **e2e (integrator extends):** after the round 8 steps, `/api/progression/standing` gets a `gameDay`;
  `/api/progression/ranking` lists `me`; `PUT /api/operations/spending {level: -100}` 200 then 409;
  the second player's loan shows a positive `loanCharges` on a settled day once it flies (or, if it
  has no flights, that `structuralProfit` = `−loanCharges` on its results); Home `standing` not null.

## Out of scope

The agenda and objectives; airline name, profile and airline value (and the ranking column); services
research and staff (other sources of characteristic points); cargo characteristics; `SAFETY` bonuses;
payroll, rent and taxes in the structural profit; star hysteresis; unlocks by stars (maps); premium
currency; alliances; loan term extension (open point); pact-js (round 10); a Pact Broker.
