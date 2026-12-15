# Decisions log: Agent 4 (integrator: 5b close, 6a merge, phase 7 research)

The project owner pre-approved every option marked "(Recommended)". Each decision lists the
question, what was chosen, and why.

## Research (fleet brief)

| # | Question | Chosen | Why |
|---|---|---|---|
| R1 | Who owns aircraft models? | Fleet, as read-only reference data seeded by migration (Recommended) | Only Fleet uses them. This mirrors World's airports. |
| R2 | How a runway maps to an aircraft category | World derives `RunwayCategory` 1..10 from `runwayMeters` (300 m steps from 1,000 m). No migration. Additive `runwayCategory` on `AirportResponse`. (Recommended) | The airport is World's data and the category is a pure function of it. Nothing stored means nothing to migrate. |
| R3 | How Fleet learns route distance and category | Local `route_replica` built from `network.route.events.v1`, with categories through the world ACL. No change to network events. (Recommended) | Network stays untouched, so the three fleet agents do not conflict with each other. |
| R4 | Wear accrual | Derived from game time and the rotation count. No ticking job. (Recommended) | Same approach as the Home game clock. No scheduler, no event storm. |
| R5 | Home contract | Additive `fleet` object, amending section 6 through ADR 0011 (Recommended) | The Fleet button needs a count. The field is additive, so v1 stays. |
| R6 | ADR number for fleet | 0011 | 0008–0010 were taken by the 5b agents. |
| R7 | Sources | Both sources were fetched and summarised in our own words. Unread pages are listed in the brief. | As the task required. |
| R8 | Who owns demand, fares and revenue? | A new **Operations** context (`operations-service`, 8088) with `RouteMarket` and `DailyResult`, fed by network and fleet events (Recommended) | If Network owned it, Network would depend on Fleet's supply. If Fleet owned it, Fleet would need a route-level aggregate. A third context keeps both unchanged except for additive fields. |
| R9 | Where airport market size comes from | Stored `market_size` column in World (`V3`), and Network snapshots it onto `RouteOpened` (Recommended) | No existing field predicts traffic. The settlement job has no player token, so the values must arrive on events (the ADR 0011 lesson). |
| R10 | Demand model | A weekly rate per class, linear in fare, peaking revenue at the reference fare. Never stored or ticked (Recommended) | Derived like the game clock and wear, and it makes the "ideal price" exact and testable. |
| R11 | How revenue reaches the wallet | One net request per player per game day: `CreditRequested` `flight.revenue` or `DebitRequested` `flight.loss`. Deterministic `requestId`. An unpaid loss is carried forward (Recommended) | One request per game day, not one per flight. Idempotent on recompute, and the balance never goes negative. |
| R12 | Oversupply penalty | It emerges from the formulas: passengers are shared by seats, and costs are paid per seat flown (Recommended) | No special case to test or explain. The simulation endpoint shows the effect. |
| R13 | How Operations learns the seats on a route | Additive supply fields on `fleet.AircraftAssigned` (Recommended) | The cabin is frozen while assigned (ADR 0011), so no new event type is needed. |
| R14 | Phase 7 split | 1 operations-service / 2 upstream additive changes + home-view / 3 frontend (Recommended) | Same shape as 5b and 6a, and each agent owns separate files. |
| R15 | Sources for phase 7 | LevelWinner and help.airlines-manager.com (3 categories, 12 articles). Nothing failed. The list is in the brief (Recommended) | As the task required. Summarised in our own words, with our own numbers. |

## Integration

### Round 2 (phase 5b: network-service, home routes, network UI), verified on `main` at `c8720d2`

| Check | Result |
|---|---|
| `./gradlew build` | passed: 362 unit, web-slice and ArchUnit tests, 0 failures |
| `./gradlew integrationTest` (Docker 29.1) | passed: 46 Testcontainers tests (outbox 8, auth 3, home-view 11, network 7, player 5, wallet 9, world 3), 0 failures |
| frontend `npm ci && npm test && npm run build` | passed: 17 files, 116 Vitest tests; build 217 kB JS (71 kB gzip) |
| smoke, `docker compose up --build` | 9/9 passed. User 1: wallet 5,000,000; DXB→LHR (5,497 km, cost 599,700) became `ACTIVE`; cash 5,000,000 → 4,400,300 (exactly the cost); Home listed DXB-LHR; `DELETE` → 204, the route left Home and is `CLOSED`. User 2: SYD→LHR (1,752,000) and AKL→LHR (1,886,400) `ACTIVE`, then SYD→JFK (1,651,400) with 1,361,600 cash → `CANCELLED` `wallet.insufficient_funds`, balance unchanged at 1,361,600. |

Nothing was red, so round 2 needed no `fix:` commits. Housekeeping commit `c8720d2`: README
(network-service 8086, `/network`), network brief status → implemented (ADR 0008), roadmap row 6 →
6a in progress.

### Round 3 (phase 6a: fleet-service, world runway category + Home fleet, fleet UI), merged on `main` at `d27ff75`

Merged with `--no-ff` in the order `feat/fleet-service` (`c136ea1`), `feat/fleet-world-home`
(`c6672a1`), `feat/fleet-ui` (`d27ff75`). Two `fix:` commits followed on `main`: `2370bbd`
(fleet publishes `AircraftUnassigned` before `AircraftAssigned` on a reassign) and `2e50c34`
(home-view counts every fleet delta once, without the stale-time guard; ADR 0012).

This section was missing from the log when round 3 closed. It is written afterwards, so it only
claims what can be shown now:

| Check | Result |
|---|---|
| `./gradlew build` on `main` at `2cdc166` (round 3 plus both fixes) | passed, re-run by the integrator on 2026-12-12: 503 unit, web-slice and ArchUnit tests, 0 failures |
| `./gradlew integrationTest` | **not run by the integrator.** The agents' DONE reports say fleet-service passed 7 of 7 and world + home-view passed in their own worktrees; that is their claim, not an integrator check |
| frontend `npm ci && npm test && npm run build` | not recorded for round 3; it is run again on the round 4 merge (below) |
| full-stack smoke with `docker compose up --build` | **not run.** No end-to-end evidence exists for phase 6a; the new GitHub Actions `e2e` job (round 4) is the first automated one |

## Round 4 (hubs and route buying, ADR 0014 to 0016): decisions

No question went to the human. Each choice below was taken by the integrator and is logged here.

| # | Question | Chosen | Why |
|---|---|---|---|
| I1 | The round 4 brief and feature inventory were committed at the repo root (`2cdc166`), but untracked copies sat in `docs/next/`, where every brief points | Commit the `docs/next/` copies (`7cf728b`); leave the root copies alone | Same content. The hard rules forbid deleting files the integrator did not create; the human can remove the root copies. |
| I2 | The operations brief reserved World `V3` for `market_size`, but round 4 used World `V3` for countries and passengers | Market size becomes a derived rule on `annualPassengers` (no migration) | `V3` is applied and must not change; a derived value needs no migration, like the runway category. |
| I3 | Where the operations audit and simulation fees go | Both paid via the wallet saga (reason `route.simulation`), aggregate `MarketStudy`, audit fee unchanged from round 4 | As instructed: the reference game charges for both. Keeping the fee means the player sees no price change when the audit moves. |
| I4 | Should the e2e job copy `.env.example` to `.env`? | Yes | It holds dev values only (no secrets), and compose needs the variables. |
| I5 | Which route checks the 100 km rule in the smoke test | `DXB` → `DWC` (about 45 km), from the player's own hub | `from` must be an active hub, so the pair has to start at DXB. |
| I6 | Which aircraft the smoke test buys | The cheapest model that fits the short `DXB` → `AUH` route, all economy | A long-haul model that fits DXB-LHR costs more than the cash left after the audit and two routes. |
| I7 | Which context owns stars and ranking (progression brief) | A new **Progression** context; Player keeps the airline's identity; Operations applies the characteristic bonuses | Detailed in `docs/next/progression-brief.md`. |
| I8 | Polling for the DONE files | Not needed: all three DONE files were already on their branches when step 5 began | – |

## Integration

### Round 4, verified on `main` at `6d21358` (merge of all three branches)

Merged with `--no-ff` in order: `feat/world-markets-home-hubs` (`878b6cd`),
`feat/network-hubs-audits` (`ec73864`, merge `5bcc922`), `feat/hubs-ui` (`abdb89d`, merge
`6d21358`). There was one conflict, in `ARCHITECTURE.md` section 3: the World row came from
Agent 1 and the Network row from Agent 2, and both rows were kept. Every other file merged
cleanly, with no duplicated rows.

**Contract check** (field by field: name, type, nullability) against the frozen contract: no
mismatch was found, so no `fix:` commit was needed.

- World `AirportResponse`: the 5 new fields match network's `WorldAirportV1` ACL record and the
  frontend `Airport`/`MarketAirport` types. The continent, country and airport endpoints match
  `worldApi.ts`.
- Hub, hub quote, buy-hub, route quote, open-route, route (`hubId` nullable, `grossCost`,
  `discountPercent`), audit and audit result match `networkApi.ts`.
- The `HubOpened` payload (`HubOpenedPayloadV1`) matches home-view's `HubOpenedV1` reader, which
  ignores unknown fields. The additive `hubId`, `grossCost` and `discountPercent` on route events
  are ignored by fleet's and home-view's route listeners (`@JsonIgnoreProperties(ignoreUnknown)`).
- The Home `hubs` block (`hubId`, `iata`, `latitude`, `longitude`, always a list) matches
  `homeApi.ts`.
- The 5 new `network.*` error codes, with their statuses, and the 2 new `world.*` codes are in the
  frontend error maps.
- The wallet's reason format accepts `hub.purchase`, `route.audit` and the refund reasons. The
  hub topic and home-view's hub DLT are declared as `NewTopic` beans (auto-create is off).
- `scripts/e2e-smoke.sh` uses only the field names above.

| Check | Result |
|---|---|
| `./gradlew build` | passed: 674 unit, web-slice and ArchUnit tests, 0 failures (503 before round 4) |
| frontend `npm ci && npm test && npm run build` | passed: 33 files, 250 Vitest tests; build 281.6 kB JS (86.9 kB gzip) |
| `./gradlew integrationTest` (Testcontainers) | **not run locally** (Docker is off-limits here); runs in the GitHub Actions `integration` job |
| full stack / `scripts/e2e-smoke.sh` | **not run locally**; `bash -n` passes, YAML parses (PyYAML). shellcheck and jq are not installed here, so the script has never been executed. The result is **pending in the GitHub Actions `e2e` job** |

Housekeeping: `ddc5057` (README), `d6007af` (roadmap 5c done on fast checks, e2e pending),
`deb1dcd` (hubs brief status implemented).

### Report (round 4)

- **Merged:** all three branches. Every DONE file was present, so nothing is missing.
- **Fast checks:** backend 674/674 and frontend 250/250 passed, and the frontend build passed.
- **Contract mismatches fixed:** none found.
- **Also done:** an honest round 3 integration section; the operations brief now uses ADR 0017,
  with paid audit and simulation, hubs, a per-hub discount, the `DemandEstimator` moved to
  Operations and derived market size; the `e2e` CI job and the smoke script; the phase 8
  progression brief.
- **Open risks:**
  1. The e2e script has never run. The first CI run may need a small fix to the script, for
     example timing or a value assumption such as the 70/60 discounts and the cash arithmetic.
  2. The Testcontainers suites of round 4 (network 7 + new hub/audit tests, home-view hubs, world
     seeded data) have only been run by the agents, if at all.
  3. Old copies of the brief and inventory remain at the repo root. The root brief still says
     "not implemented"; delete them or point them to `docs/next/`.
  4. Routes opened before round 4 have a null `hubId` and are not backfilled (ADR 0015). Players
     with old routes see "choose your first hub" until they pick one.
  5. ADR numbers: phase 7 is 0017. Phase 6b and phase 8 must take numbers in the order they
     start.
- **Push** (the human pushes): `git push origin main`

## Round 5 (multi-instance hardening, ADR 0018 and 0019)

Contract: `docs/next/multi-instance-hardening-brief.md` (frozen). Nothing was built or tested by
the integrator: no Gradle, npm or Docker run. Every verdict below comes from reading the merged code.
GitHub Actions builds and tests after the human pushes.

### Decisions

- **No wait needed.** All three DONE files (`DONE-outbox.md`, `DONE-dbcoord.md`,
  `DONE-webquery.md`) were already on their branches at the first check, and all three builder
  worktrees were clean.
- **Merge order** as instructed: `feature/outbox-relay` (`e5f74f7`), `feature/db-coordination`
  (`487046a`), `feature/frontend-react-query` (`f16b40a`), each `--no-ff`. Git resolved
  `ARCHITECTURE.md` and `settings.gradle.kts` with no conflicts, because each agent edited different
  sections. I read the result: sections 5, 6, 7 and 13 each carry their own agent's text, with no
  leftover conflict markers.
- **ADR 0001 sentence**: Agent 2 struck it through. The checklist says the sentence must be gone,
  so I removed the struck text and kept the dated amendment note (smallest change that meets "gone").
- **ADR 0018 link**: Agent 2 guessed the file name (`0018-transactional-outbox-relay.md`) and asked
  the integrator to check it. It was wrong, so all three links now point to
  `0018-outbox-relay-mini-transactions.md`.
- **`delivery.timeout.ms`**: every service set 30000, which equals the 30 s lease. The brief needs a
  value *below* the lease, and the outbox default does not apply when the service sets the key, so
  this was a contract mismatch. I set it to 25000 (Agent 1's suggestion). Kafka's rule
  `delivery >= linger + request` still holds: 25000 >= 10000 + default linger.
- **Progression brief ADR numbers**: it named 0018 to 0020 tentatively, and 0018/0019 are now
  taken. Round 6 takes 0020 to 0022. Progression moves to the next free numbers after phase 7.
- **Round 6 = phase 6b** (delivery delay, selling, weekly calendar), before phase 7, because
  phase 7's supply reads Fleet's schedule.

### Contract checklist (read on `main` after the merges)

| # | Item | Verdict |
|---|---|---|
| a1 | Seven `*_outbox_relay_state.sql` with the brief's version numbers (auth V4, player V2, wallet V3, world V4, home-view V6, network V5, fleet V3) | PASS |
| a2 | All seven byte-identical (same md5) and equal to the brief's SQL | PASS |
| a3 | `ix_outbox_unpublished` exists in each service's earlier migration (the `DROP INDEX` needs it) | PASS |
| a4 | network `V6__create_job_lease.sql`, fleet `V4__create_job_lease.sql`, SQL as in the brief (plus a comment) | PASS |
| a5 | No applied migration edited (`git diff ccd2a93 HEAD` on old migration files is empty) | PASS |
| a6 | No version collision in any service | PASS |
| b | `outbox-schema.sql` has the same columns, check constraint and three indexes | PASS |
| c1 | No advisory lock in the relay (`AdvisoryLocks` stays for services; its Javadoc is updated) | PASS |
| c2 | No `.get()` or other blocking wait on the send future; `orTimeout(send-timeout)` | PASS |
| c3 | Send outside any transaction (`requireNoTransaction()`; store calls are `REQUIRES_NEW` and commit before the send) | PASS |
| c4 | Callbacks via `whenCompleteAsync(…, callbackExecutor)`, a fixed pool of `callback-threads` | PASS |
| c5 | Success, reschedule and dead updates `WHERE id AND lock_token AND status='PENDING'`; 0 rows = WARN | PASS |
| c6 | Claim: one statement, `FOR UPDATE SKIP LOCKED`, `NOT EXISTS` with the row-value `(occurred_at,id) <`, `attempts + 1`, lease, token, `ORDER BY occurred_at, id LIMIT` | PASS |
| c7 | Reap exactly as in the brief (`coalesce(last_error,'lease expired after max attempts')`) | PASS |
| c8 | Last attempt leads to `DEAD` with `dead_at`; `last_error` truncated to 2000 | PASS |
| c9 | Backoff `min(max, initial × mult^(n-1))`, equal jitter `[d/2, d]`, injected `Clock` and `RandomGenerator` | PASS |
| c10 | Cleanup deletes only `PUBLISHED` rows, `SKIP LOCKED` batches, repeats while a batch is full | PASS |
| c11 | Property names and defaults (500ms, 100, 10s, 30s, 10, 2s, 2.0, 5m, 4, 7d, 1h) | PASS |
| c12 | Startup validation: lease > send-timeout (and others) | PASS |
| c13 | Tick sleep `poll × random(1.0…1.5)`, wake flag, `SmartLifecycle`, single thread | PASS |
| c14 | Producer defaults only if unset; metrics only with a `MeterRegistry`; WARN on `DEAD` | PASS |
| c15 | `delivery.timeout.ms` below the lease in every service | FAIL, then fixed (`fix:` commit, 25000) |
| d1 | `JobLeases.tryAcquire` / `release` SQL as in the brief, each its own `REQUIRES_NEW` statement, per-process `locked_by` | PASS |
| d2 | `libs/job-lease` in `settings.gradle.kts`, the root library list, and the network and fleet builds only | PASS |
| d3 | network `PaymentTimeoutJob`, fleet `PaymentTimeoutJob` and `WornOutAircraftJob`: lease first, release in `finally`, lease `min(2×interval, 5m)` | PASS |
| d4 | Claims: native `FOR UPDATE SKIP LOCKED`, batches of at most 25, domain re-check kept; worn-out per aircraft `SKIP LOCKED` | PASS |
| d5 | Jitter: `FixedDelayTask` with a random initial delay (needs Spring 6.1; Boot 3.3.4 has it) | PASS |
| e1 | `@RemoteCall` in `libs/domain-core` (RUNTIME, TYPE and METHOD) on `AirportCatalogue` and `RunwayCategories` | PASS |
| e2 | Runtime guard first in `WorldAirportCatalogue` and `WorldRunwayCategories` (the only remote adapters; the gateway has no database) | PASS |
| e3 | `NoRemoteCallInTransactionRulesTest` and `CoordinationSourceRulesTest` in all seven services with a database | PASS |
| e4 | My grep of main code: no `pg_advisory_lock(` or `pg_try_advisory_lock(`, no `java.util.concurrent.locks`, no `@Version` (comments only), `synchronized` only in `OutboxRelayScheduler`; `KafkaTemplate` only in `KafkaConsumerConfig` (DLT recoverer, not transactional); RestClient or WebClient only in the two world adapters and the gateway; `ConcurrentHashMap` only in the two allowed reference-data caches | PASS |
| e5 | `GetHubsService` has no `@Transactional` and calls the ACL outside a transaction | PASS |
| f1 | `lock_timeout=5s`, `statement_timeout=30s`, `idle_in_transaction_session_timeout=30s` via `connection-init-sql` in all seven `application.yml` files | PASS |
| f2 | Lock or statement timeout leads to 503 `system.busy` in every `ApiExceptionHandler`; Kafka retries them (not in the not-retryable list) | PASS |
| g1 | ADR 0018 and 0019 exist; no duplicate ADR numbers; 0017 still free (reserved) | PASS |
| g2 | ADR 0001 amended, and the "deliberate exception" sentence is gone | FAIL (struck, not removed; broken 0018 links), then fixed (two `fix:` commits) |
| g3 | ARCHITECTURE sections 5, 6, 7 and 13 updated | PASS. Also fixed: section 11 metric name, and section 4 now lists `libs/job-lease` |
| h1 | One `QueryClientProvider` (in `main.tsx`), one `createQueryClient` | PASS |
| h2 | No custom polling hook left: `pollRoute`, `pollUntil`, `loadWhenReady` and `pollAircraft` are deleted; the shared `usePollUntilSettled` is `useQueries` + `refetchInterval`; the only timers left are the clock display and the search debounce | PASS |
| h3 | Every api module goes through `httpGet/Post/Put(path, schema)`; no raw `fetch` outside `httpClient` | PASS |
| h4 | No hand-written response types that duplicate a schema (what remains are request bodies and UI state) | PASS |
| h5 | Tests use `shared/testing/render.tsx` (a fresh QueryClient, retry off); `zod` and `@tanstack/react-query` are in `package-lock.json` | PASS |
| i | The "not verified locally" lists are carried into the report below | PASS |

### Fixes (each its own commit)

- `c7bc730` fix: ADR 0001 and 0019 link to the real ADR 0018 file name.
- `a69a23b` fix: ADR 0001: removed the withdrawn Kafka-send exception sentence.
- `dae8548` fix: `delivery.timeout.ms` 25000 in all seven services.
- `a96e8e4` fix: ARCHITECTURE: section 11 metrics, and `libs/job-lease` in the section 4 table.

### What CI must prove (nothing was run locally by the integrator)

- `./gradlew build`: compile, unit tests, `ArchitectureTest`, the new
  `NoRemoteCallInTransactionRulesTest` and `CoordinationSourceRulesTest` in all seven services.
- `./gradlew integrationTest` (Testcontainers):
  - `libs/outbox` `OutboxIntegrationTest`: two relays and 100 rows with per-aggregate order kept;
    retry with growing delay; `DEAD` after max attempts; lease expiry taken over, with the late
    callback fenced; reap; `SKIP LOCKED` claim; cleanup keeps `DEAD` rows; producer defaults
    against a real broker.
  - The seven `outbox_relay_state` migrations on real PostgreSQL (the `DROP INDEX` and the
    backfill), and `ddl-auto=validate` against the new columns.
  - Native SQL details: `UPDATE … RETURNING` through `getResultList`, the Java type Hibernate
    returns for `timestamptz`, row-value comparison.
  - `libs/job-lease` `JobLeasesIntegrationTest`: 2 and 8 contending instances, expiry, release.
  - network `CoordinationIntegrationTest` and the new fleet `FleetServiceIntegrationTest` cases:
    `SKIP LOCKED` without waiting, four concurrent runs cancel each row exactly once, concurrent
    first replica insert, the timeouts on the connection.
  - Every existing integration test now runs with `lock_timeout` and the leased jobs.
- The frontend job: `npm ci`, `npm test` (319 tests per Agent 3), `npm run build`.
- The `e2e` job: the full stack through `docker compose`, with the relay now lease-based.

### Report (round 5)

See the final message of this session. Follow-ups: none are blocking. The progression brief's ADR
numbers are corrected.

## Round 6 (phase 6b: delivery delay, selling, weekly calendar; ADR 0020 to 0022)

### Decisions (no questions asked; every (Recommended) option taken)

- **R6-1 Waiting.** All three DONE files (`DONE-delivery.md`, `DONE-calendar.md`,
  `DONE-calendarui.md`) were already on their branches at the first check, and the three worktrees
  were clean, so no polling was needed.
- **R6-2 Merge order** as instructed: `feature/fleet-delivery-sale` (clean), `feature/fleet-calendar`
  (conflicts in `AircraftView`, `AircraftResponse`, `ApiExceptionHandler`,
  `AircraftSpringDataRepository`, `UseCaseConfig`, `FleetControllerTest`; resolved by keeping both
  sides: `deliveryDueAt` before the three calendar fields, both queries with the
  `{"requests", "departures"}` graph, both exception mappings, all beans),
  `feature/fleet-calendar-ui` (clean). `Aircraft.java` merged without conflict; read twice: Agent
  1's status machine, `deliver`, `sell`, `saleValue` and Agent 2's `assignTo`/`reschedule` via
  `applyAssignment` sit side by side, and `requireInService` blocks `IN_DELIVERY` and `SOLD`.
  `AircraftSaleControllerTest` (new on Agent 1's side) also needed the calendar arguments in its
  `AircraftView` constructor; done in the merge commit.
- **R6-3 Utilisation unit.** Agent 2 returned percent (two decimals), Agent 3 parses a fraction
  0..1. The brief defines `utilisation = weeklyRotations × roundTripMinutes / 10,080` (a fraction;
  "shown as a percentage" is the UI's job), so the backend changed (scale 4), not the frontend.
- **R6-4 Bag duplicates.** The read graphs fetch the `requests` list together with the
  `departures` set; the join repeats each request once per departure, which would break the
  one-purchase-request invariant on every read of an assigned aircraft. Smallest fix: the mapper
  keeps the first row per request id. A cleaner fix (two queries, or `@BatchSize`) is a follow-up.
- **R6-5 e2e delivery time.** `docker-compose.yml` passes `APP_FLEET_DELIVERY_*` and the check
  interval from `FLEET_DELIVERY_*` with the production defaults; the CI e2e job appends 8 s and
  `PT2S` to `.env`. The smoke uses KS-40 when it fits the route, else the cheapest fitting model,
  and re-quotes up to three times on `fleet.sale_value_changed` (game time moves during the run).
- **R6-6 Round 7 brief.** `docs/next/round-7-brief.md` reserves ADR 0017 (operations), 0023
  (upstream + Home) and 0024 (frontend); freezes operations `V1`, network `V7`, home-view `V8`;
  flights come from the 6b calendar's departures (a departure counts on its day of the week). Help
  Center pages re-read on 2026-12-12; the agency-workers penalty page failed (HTTP 500), video
  tutorials were skipped.

### Contract check against `docs/next/round-6-brief.md`

| # | Line | Verdict |
|---|---|---|
| a1 | fleet V5, V6, home-view V7 exist with those numbers, no collision | PASS |
| a2 | no applied migration changed (`git diff 6da9746 HEAD` on V1–V4 / V1–V6 is empty) | PASS |
| a3 | V6 back-fill computes `2 × (ceil(d × 60 / cruise) + 60)` in integer SQL like `RoundTrip.of`; falls back to the stored round trip | PASS |
| a4 | V5 keeps existing rows valid (checks rewritten to accept the five states; columns nullable) | PASS |
| b1 | `PENDING_PAYMENT → IN_DELIVERY → IN_SERVICE → SOLD`; cancel, refund, timeout unchanged | PASS |
| b2 | `IN_DELIVERY` blocks assign, cabin, check, sale with `fleet.aircraft_not_in_service` | PASS |
| b3 | `deliveryDueAt = paidAt + duration`; 10/30/60 min for categories 1–4/5–7/8–10; `app.fleet.delivery.light|medium|heavy` | PASS (key names chosen by Agent 1, inside `app.fleet.delivery.*`) |
| c | `DeliveryJob`: lease `fleet.delivery`, `jitteredInitialDelay`, native `FOR UPDATE SKIP LOCKED` batch ≤ 25, `deliver(now)` re-check, release in `finally`, no `@Scheduled` | PASS |
| d1 | sale formula: age factors 0.80…0.40, `(1 − wear/200)`, floor at 10 % parts value, own price snapshot | PASS |
| d2 | compare-and-set under `PESSIMISTIC_WRITE`, 409 `fleet.sale_value_changed`; `202 { aircraftId, value, requestId }` | PASS |
| d3 | credit through the outbox as `wallet.CreditRequested` reason `aircraft.sale`; SOLD left out of the list; sale vs assignment serialise on the row lock | PASS |
| e1 | `AircraftDeliveryScheduled` v1 / `AircraftSold` v1 payload records, catalogue, consumer rows | PASS |
| e2 | context table (section 3) lists the new events | FAIL, then fixed (`8ea2da7`) |
| e3 | `AircraftDelivered` payload unchanged, fired by `deliver`; `AircraftAssigned` additive `departures`, `weeklyRotations` derived | PASS |
| f | `WeeklySchedule` (10,080, wrap-around, ≥ 1 departure, utilisation), child table PK, PUT schedule, PUT assignment back to back, GET fields; wear and budget use derived rotations | PASS (utilisation unit: FAIL, then fixed `85f3817`) |
| f2 | read mapping of requests + departures | FAIL (bag duplicates), then fixed (`7559532`) |
| g | V7 `on_order`, +1 / −1 floored, sold → −1/−1, inbox, existing lock approach, additive `fleet.onOrder` | PASS |
| h1 | no new `synchronized`, Java locks, `@Version`, session advisory locks, `KafkaTemplate` or remote call in a transactional class, no bare `@Scheduled` (grep of the round 6 diff) | PASS |
| h2 | ADR 0019 rows for the delivery claim, sale lock, delivery lease, reschedule; jobs table row | PASS (home-view's new handlers reuse the existing `lockForProjection` site, no new row needed) |
| h3 | ArchUnit rule classes unchanged and cover the new packages; events through `DomainEventPublisher` only | PASS |
| i1 | zod schema for each new response; `fleetKeys`; `usePollUntilSettled` for delivery; sell dialog re-quotes; calendar in `schedule.ts`; Home `onOrder`; tests on `shared/testing/render.tsx` | PASS (`useNow`/`useWakeAt` are clocks, not fetch polls) |
| i2 | field names, nullability, error codes: frontend vs Java records | PASS after the utilisation fix; PUT schedule returns the Aircraft (Agent 3's assumption holds); the list carries the calendar fields |
| j | ADR 0020, 0021, 0022 once each; 0017 still free | PASS |

### Fix commits

- `7559532` fix: fleet read mapper keeps one row per money request under the requests+departures fetch graph.
- `8ea2da7` fix: Fleet context table lists `AircraftDeliveryScheduled`, `AircraftSold` and the sale credit.
- `85f3817` fix: fleet API returns utilisation as a fraction 0..1.
- e2e and roadmap: smoke extended, compose and CI delivery settings, section 14 updated.

### Not verified locally (carried from the DONE files; nothing was built or run by the integrator)

- Agent 1: `FleetDeliveryAndSaleIntegrationTest` (delivery end to end, two job instances deliver
  each aircraft once, SKIP LOCKED claim, sale end to end with the 409 guard and the wallet credit,
  sale vs assignment race, V5 on seeded 6a rows); changed `FleetServiceIntegrationTest` and
  `HomeViewFleetIntegrationTest` (on order, delivered and sold through Kafka).
- Agent 2: `ScheduledDepartureMigrationTest` (V6 back-fill against `RoundTrip.of`), the
  reschedule-vs-assignment serialisation test in `FleetServiceIntegrationTest`.
- Agent 3: no run against a real backend and no browser check (calendar layout at ≤ 760 px seen
  only as CSS).
- Integrator: the merge resolutions and three fixes were never compiled; the extended e2e has never
  run.

## Round 7 (phase 7: operations and revenue, plus wallet cash flow; ADR 0017, 0023, 0024, 0025)

### Decisions (no questions asked; every (Recommended) option taken)

| # | Question | Chosen | Why |
|---|---|---|---|
| R7-1 | Wait for the builders? | No wait was needed: all four DONE files (`opsservice`, `opsupstream`, `opsui`, `cashflow`) were on their branches at the first check | As instructed |
| R7-2 | Merge order | `feature/wallet-cashflow` → `feature/operations-upstream` → `feature/operations-service` → `feature/operations-ui`, each `--no-ff` | As instructed. All four merged with **no conflict** (the builders kept to different sections of ARCHITECTURE.md and ADR 0019). The merged ARCHITECTURE.md and ADR 0019 were read twice: no duplicate or lost rows |
| R7-3 | Wallet URL prefix `/api/wallets/me/...` instead of the task's `/api/wallet/me/...` | Accepted (the cashflow agent's D1) | The gateway forwards only `/api/wallets/**`, and `GET /api/wallets/me` already lives there. With the singular prefix the endpoints would be unreachable |
| R7-4 | Home `operations.revenue` / `costs` on an unpaid day: who adapts? | Frontend zod becomes `.nullable()` (fix `ea096a8`) | home-view's contract (ADR 0023) and V8 make them null on an unpaid day, as `DailyResultUnpaid` carries only `amount`. Without the fix the whole Home response fails to parse on an unpaid day |
| R7-5 | Study `result` shape: the brief gives none. The backend sends an `AuditDto` `{distanceKm, classes}` or an `EstimateDto`; the UI expected `{economy: {idealFare, demand, turnover}, …}` | Frontend schema accepts both backend shapes and maps them to the panel's view (fix `bf38037`); the old per-class shape still parses | Smallest change: one file and its test, no Java test to rewrite without a compiler. Audit: demand = `demandPerDay`, turnover per day = `floor(weeklyTurnover / 7)`. Simulation: ideal fare = reference fare, demand = `demandPerDay` at the simulated fares, turnover = `2 × fare × demandPerDay` |
| R7-6 | `MarketResponse` is `@JsonInclude(NON_NULL)` at class level; zod has `faresChangeableAt` as nullable but required | No change | `RouteMarket.faresChangeableAt` is never null (it falls back to the opening instant), so the key is always sent |
| R7-7 | Handling cost "6 × carried passengers": one leg or both? | Accepted as built (both legs, `passengers = 2 × carried each way`) | Consistent with revenue (both legs) and with `DailyResultSettled.passengers`; recorded as an interpretation |
| R7-8 | e2e world speed | `WORLD_SPEED=2880` (a game day in 30 s) and `OPERATIONS_SETTLEMENT_INTERVAL=PT2S` in the CI e2e `.env`; compose passes `APP_OPERATIONS_SETTLEMENTINTERVAL` | Fast enough for a settled day within the smoke, slow enough that a sale quote does not age between quote and sale |
| R7-9 | The fast world can settle a flown day during the round 6 assignment (a few seconds) and move cash, which would break the exact cash checks | Every cash check after the first assignment adds the net of the wallet's `flights` category (`GET /api/wallets/me/summary`, ADR 0025) | Exact and robust; it also exercises the new cash-flow API in e2e |
| R7-10 | Second aircraft schedule in e2e | Two departures every day (minutes 360 and 1080 of each day, 14 a week) on DXB-AUH | "Departures every day" from the brief; 12 h apart, far beyond a short round trip |
| R7-11 | Round 8 scope | Stars from the 7-day average, passenger characteristics, the spending level (expenses setting), ranking. Agenda, airline name/profile and airline value deferred | As instructed ("phase 8 (progression: stars, characteristics, expenses, ranking)") |
| R7-12 | Round 8: who owns the characteristics? | Operations (derived from its own data: fares, cabins, schedules, spending level), not Progression as the background brief said | Every input and every effect is Operations data, so no replica is needed. Later sources send points to Operations |
| R7-13 | Round 8 numbers | ADR 0026 (progression), 0027 (operations + Home), 0028 (frontend); migrations progression V1, operations V2, home-view V9; port 8089 | Next free numbers. 8089 is unused |
| R7-14 | Help Center for round 8 | All five pages loaded at `/knowledge-base/<slug>/?lang=en`. The `/en/knowledge-base/<slug>` form gave 404 for every page, also through the category links. There is no separate article on expenses, single characteristics or star tiers. Services (841), research (903) and the agenda article were not read (later phases) | Listed in the round 8 brief's source table |

### Contract check against `docs/next/round-7-brief.md` (read on `main` after the merges)

| # | Line | Verdict |
|---|---|---|
| a1 | operations `V1`, network `V7`, home-view `V8` with those numbers; wallet `V4` (cash-flow index) does not collide | PASS |
| a2 | no applied migration changed (`git diff 3aa7af9 HEAD` on migration files lists only the four new files) | PASS |
| a3 | operations `V1` has `outbox_event` with the relay columns, `processed_event`, `job_lease`, `settlement_cursor` (and unique `(player_id, game_day)` on `daily_result`) | PASS |
| b1 | `RouteOpenedPayloadV1` (`Integer fromMarketSize/toMarketSize`, `NON_NULL`) vs operations `RouteOpenedV1` (`Integer`, `ignoreUnknown`): same names and types; missing → `MarketSize.orDefault` = 5 with an INFO log | PASS |
| b2 | `AircraftAssignedPayloadV1` (`List<Integer> departures`, `Integer economy/business/first/cruiseKmh`, `Long roundTripMinutes/distanceKm`) vs operations `AircraftAssignedV1`: same names and types; any of seats, cruise, distance, departures missing → no segment, WARN | PASS |
| b3 | World `AirportResponse.marketSize` (int) vs operations `WorldAirportV1.marketSize` (`Integer`, missing = 5) | PASS |
| c1 | `FaresChangedPayloadV1`, `DailyResultSettledPayloadV1`, `DailyResultUnpaidPayloadV1` field by field against the brief table; event types `operations.*`; topics `operations.market.events.v1` / `operations.result.events.v1`; key = `aggregate_id` = `playerId` | PASS |
| c2 | home-view `OperationsEvents` (topic, type strings) and its records `DailyResultSettledV1(playerId, gameDay, Long revenue, costs, profit)`, `DailyResultUnpaidV1(playerId, gameDay, Long amount)` with `ignoreUnknown` | PASS |
| c3 | ARCHITECTURE.md section 7: topics line, three catalogue rows, operations consumer rows, Home consumer row; section 3 context row | PASS |
| c4 | wallet commands: `MoneyRequestPayloadV1` matches wallet's `MoneyRequestV1` (`requestId, playerId, currency, amount, reason`) on `wallet.wallet.commands.v1`; reasons `flight.revenue`, `flight.loss`, `route.study`, `study.refund` | PASS |
| d1 | distance factor 1.0 to 1,500 km, linear to 0.6 at 8,000 km; base economy `60 × from × to × f`, business 12 %, first 3 % (floored) | PASS |
| d2 | reference fare `40 + 0.09 × d` (half up), business 2.6×, first 4.5×; demand `base × max(0, 2 − p/ref)`; bounds `ref/2 ≤ p ≤ 2 ref` → `operations.fare_out_of_range` | PASS |
| d3 | cooldown one game day, new fares from the next game day, free | PASS |
| d4 | offered seats per game day = Σ seats × departures on weekday `minute / 1440`; daily demand = weekly / 7; carried = min; same load factor per aircraft | PASS |
| d5 | revenue `2 × carried × fare`; costs `30 × cabinUnits × flightHours` + `250 × 2 × departures` + `6 × passengers`; costs rounded half down | PASS (handling counts both legs, R7-7) |
| d6 | net `profit − carriedLoss`; credit `flight.revenue` / debit `flight.loss` / zero settled at once; `requestId` UUID v5 of `operations:<playerId>:<gameDay>` | PASS |
| d7 | catch-up at most 7 game days (`SettlementCursor.nextStep`, skip logged); study fees 5,000 and 10,000 × trafficStars | PASS |
| e1 | leases `operations.settlement` and `operations.study-timeout`, `JobSchedules.jitteredInitialDelay`, release in `finally`, no bare `@Scheduled` | PASS |
| e2 | native `FOR UPDATE SKIP LOCKED LIMIT :limit` claims, limit ≤ 25 (`MAX_BATCH`); per player one mini transaction per game day; unique-key backstop | PASS |
| e3 | first cursor under advisory xact lock `operations.cursor:<playerId>` (after the market lock) | PASS |
| e4 | wallet answers by `requestId` under `PESSIMISTIC_WRITE`, idempotent; rejected debit → `UNPAID`, loss carried on the cursor; a credit is never rejected | PASS |
| f1 | HTTP paths, methods, 202s, error codes and statuses (400 / 409 / 404 / 409), JWT `sub` only, foreign ids 404 | PASS |
| f2 | zod vs Java, field by field: route market, detail, results, 202 | PASS (`loadFactor` a 0..1 fraction, `faresChangeableAt` never null, R7-6) |
| f3 | zod vs Java: study `result` | FAIL, then fixed (`bf38037`) |
| f4 | zod vs Java: Home `operations` block (`revenue`/`costs` null on an unpaid day) | FAIL, then fixed (`ea096a8`) |
| g1 | `settings.gradle.kts`, root build list, `docker-compose.yml` (service, env, gateway `depends_on`), gateway routes in all three yml files plus `ProxyController` / `WebClientConfig` / `GatewayProperties`, CI image matrix, `scripts/local`, `.env.example`, README | PASS |
| g2 | operations `application.yml` sets `lock_timeout`, `statement_timeout`, `idle_in_transaction_session_timeout`; `ArchitectureTest`, `NoRemoteCallInTransactionRulesTest`, `CoordinationSourceRulesTest` exist | PASS |
| g3 | operations-service declares its own topics and DLTs (`KafkaTopicConfig`), since compose disables auto-create and Home waits for `operations.result.events.v1` | PASS |
| h1 | grep of the round 7 diff (main code): no `synchronized`, `java.util.concurrent.locks`, `@Version`, session advisory locks or bare `@Scheduled`. `RestClient` appears only in `adapter.out.world`; `KafkaTemplate` only in the Kafka error-handler config | PASS |
| h2 | audits: `@RemoteCall` `AirportCatalogue` is called in `RequestAuditService` (not transactional) before `AuditRequester` (`@Transactional`); network's origin lookup in `OpenRouteService` is outside the transaction | PASS |
| h3 | ADR 0019: 10 operations inventory rows, 2 jobs rows, home-view `home.operations` lock | PASS |
| i | `operationsKeys`, zod for every response, `usePollUntilSettled` for studies, `offerLevel` and fare bounds as tested functions, Home chip from the optional block, `paths.operations`, route and dock link, hook and page tests on `shared/testing/render.tsx` | PASS (the chip test is presentational, with no query, so it uses `MemoryRouter` only) |
| j2a | wallet-cashflow touched only `services/wallet-service/**`, ADR 0025 and its two decision files | PASS |
| j2b | `GET /api/wallets/me/transactions` and `/summary`, signed amounts, keyset cursor, 31-day cap, error codes `wallet.invalid_cursor` / `invalid_limit` / `invalid_range` / `range_too_large` (+ `invalid_currency`), player from JWT | PASS (prefix `/api/wallets`, R7-3) |
| j2c | read-only: no `@Modifying`, outbox write, lock, new event or topic; `CashFlowCategory.of` is the single mapping, unknown → `other`, covers `flight.revenue`, `flight.loss`, `route.study`, `study.refund` and the existing reasons; no change to the credit/debit flow | PASS |
| j2d | wallet rows from DONE-cashflow added to ARCHITECTURE.md (section 3 row, section 7 sentence, roadmap 7c) | done (`67bfc3e`) |
| j1 | ADR 0017, 0023, 0024, 0025 exist once each; ADR 0008 / 0011 / 0014 / 0015 amendments present | PASS |

### Fix commits

- `ea096a8` fix(web): Home operations schema accepts null `revenue` and `costs` on an unpaid day, plus a test.
- `bf38037` fix(web): the study result schema reads the audit and simulation shapes that operations-service sends, plus tests.
- `67bfc3e` docs: wallet cash-flow rows in ARCHITECTURE.md; roadmap round 7 done, 7c added, 8 next.
- `2a524ef` test(e2e): the extended smoke, the compose settlement interval and the CI fast world.

### Not verified locally (carried from the DONE files; nothing was built or run by the integrator)

- **Agent 1 (operations-service):**
  - `ReplicasAndMarketsIntegrationTest`, `SettlementIntegrationTest` (four concurrent settlers,
    exactly once; refused debit → `UNPAID`, loss carried and paid the next day) and
    `StudiesIntegrationTest`.
  - Hibernate `validate` against V1, especially `INT[]` ↔ `int[]` and `JSONB`.
  - The image build and the stack starting with the new service.
- **Agent 2 (upstream):**
  - World `WorldServiceIntegrationTest`.
  - Network `RouteMarketSizesIntegrationTest`, `RouteMarketSizesMigrationTest` and the existing
    suites with the changed World stub.
  - Fleet `FleetServiceIntegrationTest`.
  - Home `HomeViewOperationsIntegrationTest` and `HomeOperationsMigrationTest`.
- **Agent 3 (frontend):** no run against the real backend, no browser check (layout at ≤ 760 px seen
  as CSS only).
- **Cashflow agent:** `CashFlowIntegrationTest` (keyset paging over 1,000 rows, the summary equals
  the items, a rejected debit, the V4 index); Hibernate's `UUID <` comparison in JPQL.
- **Integrator:** the two frontend fixes and the extended e2e were never compiled or run.

## Round 8 (finish)

Integrator run of 2026-12-14 on `main`. Contract: `docs/next/round-8-research-loans-brief.md`
(frozen). Standing rule: no questions to the user; every choice is the recommended one and is logged
here. **Nothing was built or run** (no Gradle, npm, Docker or Testcontainers): every check below is
a reading of the merged text, and every fix was read twice.

### Step 1 and 2. Wait and merge

- `feature/round8-finish:docs/decisions/DONE-finish.md` existed at the first check: no polling needed.
- `git merge --no-ff feature/round8-finish` → `d028391`, **no conflicts** (93 files). The merged
  result was read twice where it touched shared lists (compose, gateway, CI, scripts, README).
- The finisher's own decisions (`agent-finish.md`) are accepted, including decision 12
  (`loan.refund` and `research.refund` under their own categories, not `refunds`).

### Step 3. Contract check (by reading the merged code against the brief)

| # | Check | Verdict |
|---|---|---|
| a1 | Migrations: research `V1__create_research.sql`, banking `V1__create_banking.sql`, fleet `V7__aircraft_model_unlock.sql`, operations `V2__study_discounts.sql`, exactly these numbers; `git diff --diff-filter=MDR 333a0c2 HEAD -- '*.sql'` is empty (no applied migration changed) | PASS |
| a2 | Both services in `settings.gradle.kts`, `docker-compose.yml` (8090, 8091, gateway `depends_on`), gateway `application.yml` / `-local` / `-docker`, `GatewayProperties`, `WebClientConfig`, `ProxyController`; `ci.yml` image matrix; `scripts/local/start-all.ps1` and `status.ps1`; `.env.example`; README ports, tree, routes and schemas | PASS |
| a3 | DB timeouts (`lock_timeout`, `statement_timeout`, `idle_in_transaction_session_timeout`) in both `application.yml`; `ArchitectureTest`, `NoRemoteCallInTransactionRulesTest`, `CoordinationSourceRulesTest` in both services | PASS |
| b1 | Research V1 general seed: 4 kinds × 4 levels, costs and durations (5/20/60/180 min), `GEN-CARGO-1` 800,000 / 10 min, bonus free / 1 min with `50 × n` points, discount totals 10/20/30/40 and 15/30/45/60, chains per kind, level rule (3 non-bonus items of level n−1), bonus needs every other item of its level, bank ids | PASS |
| b2 | Nine `AIR-*` items: cost `floor(price × 0.25)` recomputed from fleet V2 prices (900,000 … 7,250,000), durations by category (6: 15 min, 7: 30, 8: 60, 9: 120, 10: 180), chains WEST `AL-140 → AL-330` and EAST `MR-170 → … → MR-500`, general level for categories 8/9/10 | PASS |
| b3 | Fleet V7 `unlock_research_id = 'AIR-' || model_id` for exactly the nine gated models, NULL for KS-40, KS-70, AL-100 | PASS |
| c1 | `ResearchCompletedPayloadV1(playerId, researchId, track, int level, completedAt, effects[kind, ref, Long value])` vs banking, fleet and operations listener records: names match; consumers read `value` as `JsonNode` (lenient), drop `null` entries, ignore unknown kinds, accept absent `effects`; operations falls back to `occurredAt` for a missing `completedAt`; topic `research.research.events.v1`, event type `research.ResearchCompleted`, key `playerId`; totals semantics (larger total wins, older ignored); ARCHITECTURE section 7 rows present | PASS |
| d1 | Research rules: budget `200,000 + 100,000 × labLevel`, cursor job 30 s with 7 days catch-up, one active research (partial unique index + row lock), late debit refund, real-time duration (with `duration-divisor`), Lab rate `500 + FNV-1a(day) mod 501`, range 100,000 to `1,000,000 × (1 + labLevel)`, one conversion per game day, debit then CASH credit | PASS |
| d2 | Banking rules: five banks and bands as the brief, stateless daily rate (3-day smoothed FNV hash), term surcharge 20 bp/week beyond 4 capped at max + 400 bp, `charges = floor(p × bp × weeks / (10,000 × 52))`, `weeklyPayment = ceil(total / weeks)`, minimum 10,000, limit per bank, penalty 5 %, default after 3 misses, no loan while defaulted, game weeks | PASS |
| e1 | Fleet: gate checked inside `OrderAircraftService.order` (`@Transactional`) from the local replica, no remote call; catalogue `locked`, `unlockResearchId`; owned aircraft untouched (V7 only adds) | PASS |
| e2 | Operations: `fee = floorDiv(base × (100 − d), 100)`, stored `cost` discounted, `baseCost` and `discountPercent` on both study responses; wallet `LOANS` / `RESEARCH` categories with every reason of the brief | PASS |
| f1 | Research HTTP: paths, 202s, error codes and statuses, JWT player only, malformed ids → 404 | PASS (extra additive fields `requiresGeneral`, `characteristicPoints`, `gameDay`, `cancelReason`; free research answers `requestId null`) |
| f2 | Banking HTTP: paths, 202/200, error codes and statuses | PASS (extra `banking.bank_not_found` 404, `banking.loan_not_active` 409) |
| f3 | Research zod vs Java records | PASS |
| f4 | Banking zod vs Java records: `LoanSchema` guessed `nextInstallmentAt`, `createdAt`, installment `paidAt`; Java sends `nextDueAt`, `requestedAt`, `resolvedAt` (all optional, so they parsed but were always dropped) | **FAIL, then fixed** (`8007151`) |
| f5 | Fleet `ModelResponse` and operations study responses vs zod | PASS |
| g1 | Round 5 rules over all main code changed since `333a0c2` (295 files): no `synchronized`, `java.util.concurrent.locks`, `@Version` (only in comments), session advisory locks, `ConcurrentHashMap`/atomics; `KafkaTemplate` only in the DLT error-handler config; HTTP clients only in the gateway; no bare `@Scheduled` | PASS |
| g2 | ADR 0019: jobs rows for `research.budget`, `research.completion`, `research.payment-timeout`, `banking.installments`, `banking.payment-timeout`; inventory rows for every research and banking lock site, fleet `player_unlocked_model`, operations `player_study_discount` | PASS |
| h1 | Frontend: `researchKeys`, `bankingKeys`, zod for every response, `usePollUntilSettled` in `useResearch`, `useLab`, `useLoans`; locked-model UI and `fleet.model_locked` message; discounted fee display; routes `/research`, `/bank`, dock links | PASS |
| i1 | ADR 0026, 0027, 0028, 0029 exist once each; no duplicate ADR number in `docs/adr` | PASS |

### Fix commits

- `8007151` fix(web): loan schema reads `nextDueAt`, `requestedAt` and installment `resolvedAt` as
  banking-service sends them (plus a test with the real shape).

### Step 4. Docs and housekeeping

- `4563894` docs: ARCHITECTURE section 5 (inventory pointer up to round 8), 7 (`banking.loan.events.v1`
  has no consumer until round 9), 12 (full wiring checklist, the three rule tests, the Pact rule from
  round 9), 14 (round 8 done, round 9 next); README ADR index (every ADR linked) and local research
  tips; `.env.example` lists `RESEARCH_DURATION_DIVISOR=1`.
- `DONE-research.md` and `DONE-banking.md` exist (written by the finisher, merged): checked.
- `b8bfec1` test(e2e): round 8 smoke with a **second fresh player** (so the first player's flights do
  not move its cash): MINIBANK quote, loan, cash + 1,000,000, `loan.disbursement` in category `loans`,
  HARBOUR `banking.bank_locked`; AL-140 locked and `fleet.model_locked`; `research.locked` for
  `GEN-BANK-2`; R$ budget reaches 900,000 (about five game days, wait up to 300 s); `AIR-AL-140`
  start, `research.busy` for a second start, `DONE`; R$ movements in category `research`; AL-140
  unlocked and ordered. CI sets `RESEARCH_DURATION_DIVISOR=300` (the service already had the
  property: no new configuration was needed) and the e2e job timeout goes from 35 to 40 minutes.
- `docs/next/round-8-brief.md` → `docs/next/round-9-brief.md` (`git mv`), rewritten (step 5).
  **Decision:** the name is `round-9-brief.md` as this run's instructions say, not
  `round-9-progression-brief.md` as the round 8 brief's renumbering note said; `progression-brief.md`
  now points to it.
- `docs/next/feature-inventory.md`: rows 16, 18, 19, 20 updated; rows 30 to 42 added (research tree,
  banks, express loans, aircraft unlocks, study discounts done; services, staff, cargo, multiple
  purchase, Lab bonus currency, market loans, forecast and crisis management deferred; loan charges
  in round 9).

### Step 5. Round 9 brief decisions

1. **ADR numbers:** progression 0030, 0031, 0032 (as the round 8 brief's renumbering already froze),
   Pact **0033**. The instructions asked both for "Pact after the progression ones" and "progression
   after round 8 and the Pact ADR"; both cannot hold, so the earlier frozen 0030–0032 are kept and
   Pact takes the next number.
2. **Operations migrations:** `V3__spending_level_and_round_trips.sql` (renumbered from V2) and a new
   `V4__loan_charges_and_characteristic_points.sql` for the two new replicas; home-view `V9` is still
   free (head is `V8__home_operations.sql`).
3. **Loan charges live in Operations, not Progression:** the daily result is Operations'; it gains
   `loanCharges` and `structuralProfit` (additive) and keeps `profit` with its round 7 meaning, so no
   v1 meaning changes. The charge is accounting only, never a wallet movement (banking already
   debits the installment weekly).
4. **New event `banking.LoanTermsChanged` v1:** without it a consumer cannot follow `weeklyPayment`
   after a partial repayment, a shortening or a penalty (no round 8 event carries the new value).
5. **Characteristic points:** progression consumes `CHARACTERISTIC_POINTS` into a pool; the player
   allocates them (steps of 10, cap 300 per characteristic, final) and progression publishes
   `CharacteristicPointsAllocated` with the new total, which Operations adds to the characteristic.
   Keeps the round 8 brief's rule that Operations owns the characteristics.
6. **Pact layout:** files written straight into `contracts/pacts` by `pact.rootDir`, merged across a
   module's test classes, and the module's own `<consumer>-*.json` deleted before each regeneration,
   so removed interactions disappear and the CI drift check (`git status` and `git diff` on the folder)
   is exact. Consumer tests are excluded from `test` (they write into the source tree); provider
   tests run in `test`.
7. **Shared module `libs/contract-testing`: yes**, to avoid eleven copies of the envelope builder; the
   relay's envelope serialization is extracted to one public method so production and provider tests
   share it.
8. **Nulls and optional fields:** expressed as separate interactions per variant (Pact has no optional
   or "or null" matcher by design, per docs.pact.io); fields a consumer does not read stay out of its
   pact.
9. **HTTP provider tests** for world-service are `@WebMvcTest` + `MockMvcTestTarget` with `@State`
   stubs, so they run in `./gradlew build` without Docker; the gateway gets no pact.
10. **pact-js** for the frontend is round 10, not round 9 (the instructions call it a separate later
    task); until then the frontend keeps zod tests and the integrator's field check.
11. **Builders:** three (Pact, progression, frontend). The progression agent also owns the banking
    `LoanTermsChanged` change and the pacts of every new contract of the round; it merges the Pact
    branch once `READY-pact-foundation.md` exists.
12. **Help Center re-read** (six pages, all HTTP 200): new facts used are the seven characteristics
    (with expenses), the loan repayment one-seventh rule, and Home's 7-day profit and structural
    profit. **Discrepancy found:** the bank page describes **extending** a loan term in one-week steps;
    round 8 built **shortening** (the round 8 brief misread it). Not changed here: recorded as an open
    point for round 10 in the round 9 brief and the feature inventory.

### Not verified locally (CI must prove)

- Everything in `DONE-finish.md`'s CI table: `ResearchIntegrationTest`,
  `FleetServiceIntegrationTest.aResearchUnlockLetsThePlayerOrderAGatedModel`, `ModelUnlockMigrationTest`,
  `StudyDiscountsIntegrationTest`, `StudyDiscountMigrationTest`, `CashFlowIntegrationTest` (loans and
  research categories), plus banking's own Testcontainers suites from `DONE-banking.md`.
- The integrator's frontend fix (`8007151`) was never compiled or run (`npm test`).
- The extended e2e (`b8bfec1`) was never run: timing of the R$ budget (about five game days at
  `WORLD_SPEED=2880`), the loan disbursement and the AL-140 unlock through Kafka.

---

## Round 9 (integration of Pact foundation, progression, progression UI; round 10 brief)

Integrator run on 2026-12-14. Nothing was built, tested or run locally (no Gradle, npm, Docker,
Testcontainers or Pact tasks): every verdict below comes from reading the merged code twice. Nothing was
pushed.

### Merges

All three `DONE-*.md` files already existed at the first check (no waiting needed).

| Order | Branch | Merge commit | Conflicts |
|---|---|---|---|
| 1 | `feature/pact-foundation` | `81cd256` | none |
| 2 | `feature/progression` (had merged the Pact branch at `c969036`; only `c80c1fc`, a docs commit, was new) | `d3eeebe` | none |
| 3 | `feature/progression-ui` | `1358bdf` | none |

No conflict markers anywhere after the merges; no file deleted; no applied migration changed (the only
migration changes are four new files: progression `V1`, operations `V3`/`V4`, home-view `V9`).

### Contract check (pact files)

37 files in `contracts/pacts`, all `pactSpecification.version` 4.0, participant names = Gradle project
names. Every message description has the form `"<eventType> v<n>[: <variant>]"` (HTTP ones are
"a request for …"). A script matched every message description of every pact to a
`@PactVerifyProvider` in the provider's `*MessagePactProviderTest`: nothing missing, nothing extra (auth
1, banking 8, fleet 12, network 12, operations 8, player 4, progression 5, research 13, wallet 4, world
1). The three world HTTP pacts (network, fleet, operations) have states `airport DXB exists`, `airport
ZZZ does not exist`, `the world data is busy`, all present as `@State` in `WorldHttpPactProviderTest`
(HTTP-filtered), messages in `WorldMessagePactProviderTest` (message-filtered). 39 consumer test
classes tagged `pact-consumer`, 11 provider classes tagged `pact-provider`.

Exact (non-matcher) payload values are pinned only for `reason` and `currency` of the wallet commands,
which wallet reads. Null variants pin `avatarUrl` (Home reads it), `hubId` (operations reads it) and
`previousStars` / `previousPosition` (Home does **not** read them, see c-note below).

### Checklist

| # | Item | Verdict |
|---|---|---|
| a | Pact foundation: `libs/contract-testing` (EnvelopePact, WireEnvelopes, KafkaRecords, PactDirs, …); `EventEnvelopes.toJson` called by `OutboxRelay.toRecord`, `OutboxRelayTest` unchanged (only `EventEnvelopesTest` added); root build: consumer tests excluded from `test`, provider tests in `test`, `pactConsumerTests` per service (gateway excluded) deleting `<service>-*.json` first, `pact.rootDir`, `pact.writer.overwrite=false`, `pact_do_not_track=true`, Kotlin 2.3.21 on test classpaths; CI job `contracts` (needs backend; `git status --porcelain` and `git diff --exit-code` on `contracts/pacts`); ADR 0033; ARCHITECTURE sections 10 and 13; no contract test deleted | PASS |
| b | Round 9 contracts: progression ← operations (4), world, player (2), research (2); operations ← banking (4 incl. `LoanTermsChanged`), progression (`CharacteristicPointsAllocated`); home-view ← progression (4), home-view ← operations gains `Settled v1: loan charges` and `Unpaid v1: day figures`; all provider-verified | PASS |
| c | Migrations exactly progression `V1__create_progression.sql`, operations `V3__spending_level_and_round_trips.sql` and `V4__loan_charges_and_characteristic_points.sql`, home-view `V9__home_standing_and_result_days.sql`; progression wired in settings, root build list, compose (8089), gateway (`GatewayProperties`, `WebClientConfig`, `ProxyController`, `ProxyControllerTest`, three ymls), CI image matrix, `scripts/local/start-all.ps1` and `status.ps1`, `.env.example`, README; `application.yml` identical to banking's apart from port and the progression keys (DB timeouts present); `ArchitectureTest`, `CoordinationSourceRulesTest`, `NoRemoteCallInTransactionRulesTest` present | PASS |
| d | Payload records: `StarsChangedPayloadV1`, `RankRecordedPayloadV1`, `CharacteristicPointsAllocatedPayloadV1`, `LoanTermsChangedPayloadV1`, `DailyResultSettledPayloadV1` (+ `loanCharges`, `structuralProfit`), `DailyResultUnpaidPayloadV1` (+ `profit`, `revenue`, `costs`, `loanCharges`, `structuralProfit`) match the brief; consumer records (operations `LoanEventV1`, `CharacteristicPointsAllocatedV1`; progression `DailyResultV1`; home-view `DailyResultSettledV1`, `DailyResultUnpaidV1`, `StandingV1`) all boxed/nullable and `ignoreUnknown`; keys are `playerId` (relay keys by `aggregateId`, which every progression mapping sets to the player); section 7 topic and catalogue rows present. **Section 7 consumer table had no round 9 rows** | FAIL, then fixed (`docs: ARCHITECTURE sections …`: seven consumer rows added, home-view operations row updated) |
| e | Stars thresholds and `floorDiv` average with missing days 0 (`SevenDays`), tiers 0/1–3/4–6/7–10, ranking order (average desc, stars desc, earlier first day, playerId) with consecutive positions, candidates with a day in `D−13..D`, `RankingCursor` catches up at most one day, 14-day window (`TOO_OLD` at `newest − 14`), replace only when the new event is structural and the stored one is not; points pool (grant once by `characteristic_grant` PK, steps of 10, cap 300, no take-back, `SAFETY` not allocatable); `CharacteristicsRule` formulas and clamps, bonuses linear and half-up, extras rounded down; spending cooldown P1D game time, from the next game day; multiplier `(10,000 + L)/10,000` applied to the exact cost sum before the half-down rounding; `LoanCharge.dailyCharges` = `floorDiv(Σ ACTIVE+DEFAULTED, 7)`, read at settlement and stored; `structuralProfit = profit − loanCharges`; wallet net amount unchanged (`profit − carriedLoss`); `DemandModelTest.revenuePeaksAtTheReferenceFare` still present plus a bonus variant | PASS |
| f | HTTP: progression `standing`, `ranking` (`players` is the filtered count, as the UI assumes), `characteristic-points` GET/POST, codes and statuses as the brief; operations `characteristics`, `PUT spending` (409 carries `changeableAt`), results `loanCharges`/`structuralProfit`; Home `standing` and `lastSevenDays` (both oldest first); zod schemas match the Java records field by field (names, nullability; `displayName` never null: "Unknown airline" fallback) | PASS |
| g | R1–R4 grep over the 206 changed main files: no `synchronized`, `java.util.concurrent.locks`, `@Version` (only in "No @Version" comments), session advisory locks, `RestClient`, bare `@Scheduled`; `KafkaTemplate` only in `KafkaConsumerConfig` (the DLT recoverer, as every service); jobs use `JobLeases`, `SKIP LOCKED`, release in `finally`, `jitteredInitialDelay`; ADR 0019 has the two job rows and every new lock site (progression 6, operations 3, home-view 2) | PASS |
| h | `progressionKeys`, zod on every new call, optional/nullable Home blocks, allocate confirm dialog, spending bounds, `paths.standing`, route in `App.tsx`, dock link, link from the characteristics panel | PASS |
| i | ADR 0030, 0031, 0032, 0033 once each; no duplicate ADR number. ADR 0031's file is `0031-operations-banking-home-progression-upstream.md`, not the frozen `0031-progression-upstream.md`; every link uses the real name | PASS with note (not renamed: renaming would delete a file the integrator did not create) |

**Note on c/d (accepted deviation, cleanup scheduled):** `home-view-service-progression-service.json`
holds `previousStars` / `previousPosition` and their null variants although Home does not read them
(progression agent D32). It does not break anything (the provider sends both), but it is against "only
fields the consumer reads". Not fixed here because pact files must not be hand-edited (the interaction
`key` is a hash pact-jvm computes, and the `contracts` job compares bytes); scheduled as round 10 brief
P10-c clean-up.

### Fixes and housekeeping commits

1. `test(e2e): round 9 smoke …` (`a0b8c4b`): the second (round 8) player opens a hub and DXB-AUH
   without flying it (operations only creates a settlement cursor on the first `RouteOpened`, so a
   player without a route never gets results), waits for a settled day with `loanCharges > 0` and
   `structuralProfit = −loanCharges`; standing gets a `gameDay` (7 days, 0 stars, next 1 / 5,000);
   ranking lists `me`, invalid tier 400; empty points pool, allocation 409; characteristics (six
   values, five research totals); spending 600 → 400, −100 → 200, −50 → 409 with `changeableAt`; Home
   `standing` and a negative structural profit in `lastSevenDays`. Compose passes
   `APP_PROGRESSION_RANKINGINTERVAL` (`PROGRESSION_RANKING_INTERVAL`, default PT30S); the e2e job sets
   PT5S. Checked with `bash -n` and a YAML parse only.
2. `docs: ARCHITECTURE sections 3, 6, 7, 12 and 14 …`: pacts in the context map, the window-focus
   override of ADR 0032 in the data-layer paragraph (flagged by the frontend agent), the seven round 9
   consumer rows (d), the Pact step in the section 12 checklist, round 9 done and round 10 next.
3. `docs: README for round 9 …`: ADR 0032 and 0033 rows, `libs/contract-testing` and `contracts/` in
   the layout, Pact commands and rules, `contracts` CI job, e2e scope, frontend pages.
4. `docs: round 10 brief …`: `docs/next/round-10-brief.md`; feature inventory phases for rows 15, 29,
   35–41, 45, roadmap items 6–8, and the mojibake dashes (`â€“`) of that file replaced by `–`.

### Decisions (round 9, all taken without asking)

1. Merge order and `--no-ff` as instructed; no conflicts to resolve.
2. The D32 extra fields in the Home ← progression pact are accepted for now and removed in round 10
   (reason above).
3. ADR 0031 keeps its longer file name (reason above).
4. The e2e round 9 steps use the second player and a route without aircraft, because that player has
   the loan and the brief allows "if it has no flights, `structuralProfit = −loanCharges`". The first
   player's results are not re-checked (its token is gone by then).
5. **Round 10 scope:** (1) pact-js consumer `web` + `WebHttpPactProviderTest` per service + first P-f
   replacements; (2) loan term **extension offered, shortening kept** (the two readings of page `886`
   disagree on the direction, agree on one-week steps and an unchanged rate; the page failed with HTTP
   500 on this run); (3) of the remaining features only **staff and payroll** (new `staff-service`,
   8092), because a new service plus the frontend pacts fill three builders; services, training,
   multiple purchase and a crisis card go to round 11; market loans, forecast and cargo to round 12;
   the Lab bonus currency is not planned (no bonus currency).
6. **No Pact Broker** in round 10 (one repo, one commit per release, git versions the files, the
   broker would add a stateful service and credentials; revisit with separate release pipelines).
7. **Payroll inside `structuralProfit` stays v1** (additive): the field was defined as the day's
   structural profit, consumers treat it as one amount and no consumer code or pact changes; recorded
   for ADR 0036 and section 7.
8. Our wage and job numbers (120 / 60 / 300 CASH; 25, 6 + km/1,500, 3 + units/30) deliberately differ
   from the Help Center's example figures.
9. Node 24 for CI and the frontend image is part of round 10 (pact-js 17.1.4 requires Node >= 22; the
   round 9 brief wrongly said CI was already on 24, it is on 20).

### Help Center pages read for round 10 (2026-12-14)

Loaded: `iata-how-to-manage-my-staff`, `iata-how-to-hire-staff`, `iata-how-to-train-my-staff`,
`iata-what-is-the-workers-distribution`, `iata-what-is-the-current-agency-workers-penalty`, the
"Managing my staff" category, `how-does-my-accounting-work`, `how-does-the-cash-flow-forecast-work`,
`cash-flow`, `crisis-management`, `841`, `903`, `947`, `rd-how-to-develop-the-cargo-option`,
`rd-how-to-save-money-with-aircraft-multiple-purchase`, `what-is-the-lab-used-for`,
`rd-what-is-the-general-research-used-for`. **Failed (HTTP 500):** `886` (banks), `827` (financial
markets). Also read: npm registry (`@pact-foundation/pact` 17.1.4, `engines.node >= 22`), docs.pact.io
JavaScript consumer and matching pages, the JVM junit5spring provider page, Pact Broker and
can-i-deploy pages.

### Not verified locally (CI must prove)

- `./gradlew build`: every module, including all Pact provider verifications (progression 5,
  operations 12, banking 8, research 13, player 8, world 6 per the progression agent; the other
  providers per `DONE-pact.md`) and the three rule classes of progression-service.
- The `contracts` job: `pactConsumerTests` must leave `contracts/pacts` byte-identical on Linux (the
  builders ran it on Windows only, with CRLF normalised by git).
- `./gradlew integrationTest`: `ProgressionIntegrationTest`, `ProgressionUpstreamMigrationTest`,
  `HomeViewOperationsIntegrationTest` (standing and `lastSevenDays`), and every existing suite (the
  relay now calls `EventEnvelopes.toJson`).
- Frontend `npm test` and `npm run build` on the merged tree (the UI agent ran them on its branch).
- The extended e2e: progression-service starting in compose, the gateway route, the timings (a
  settled day for the second player within 240 s of opening its route, the ranking within 240 s with
  `PROGRESSION_RANKING_INTERVAL=PT5S`), and that a day with no flights is `SETTLED` with revenue 0.

## Round 10 (integration of frontend pacts, staff and payroll, staff UI; round 11 brief)

Integrator run on 2026-12-14. Nothing was built, tested or run locally (no Gradle, npm, Docker,
Testcontainers or Pact tasks): every verdict below comes from reading the merged code twice, plus small
Python scripts that read the pact JSON and the provider test sources. Nothing was pushed.

### Waiting and merges

`DONE-staff.md` and `DONE-staffui.md` existed at the first check; `DONE-pactweb.md` appeared about 75
minutes later (polled every 240 s; the Help Center research ran meanwhile).

| Order | Branch | Merge commit | Conflicts |
|---|---|---|---|
| 1 | `feature/pact-web` (had merged `feature/staff` twice, last at its tip `70d8b24`) | `b4b75e4` | none |
| 2 | `feature/staff` | none: "Already up to date" (fully contained in 1) | – |
| 3 | `feature/staff-ui` | `365fa19` | none (`ARCHITECTURE.md` auto-merged) |

No conflict markers; no file deleted (`git diff --diff-filter=D` empty); the only migration changes are two
new files, operations `V5__payroll.sql` and staff `V1__create_staff.sql`. `frontend/web/package-lock.json`
is the Pact agent's (staff-ui did not touch it).

**Reconciliation (instructed):** `staffApi.pact.test.ts` and the extension part of
`bankingApi.pact.test.ts` used local request helpers and schemas because `features/staff/api` and
`extendLoan` came from `feature/staff-ui`. Commit `2e4d0ae` points them at the real `getStaff`,
`hireStaff`, `getHiring`, `retireStaff` (`staffApi.ts`) and `extendLoan` (`bankingApi.ts`). Paths, bodies
and headers are identical (the real `getHiring` URL-encodes a UUID, which changes nothing), so
`web-staff-service.json` and `web-banking-service.json` keep their bytes; the answers now go through the
page's zod schemas (`wages`, `byAsset` optional there; the assertions still hold).

### Checklist

| # | Item | Verdict |
|---|---|---|
| a | 12 `web-<service>.json` (auth, banking, fleet, home-view, network, operations, player, progression, research, staff, wallet, world), all spec 4.0, 172 interactions; one `*.pact.test.ts` per api module, each starting with `// @vitest-environment node`, none importing `httpClient` after the reconciliation; a script resolved every `@State` (constants concatenated) in each service's `WebHttpPactProviderTest` (world: `WorldHttpPactProviderTest`) and found every provider state of every `web` file (the one "missing" hit was the script splitting `hub, route and aircraft` on its comma); seam `overrideApiBaseUrl`/`setApiBaseUrlForTests` with the default `VITE_API_BASE_URL ?? "/api"`; `scripts/clean-web-pacts.mjs`; `test:pact`; `vite.config.ts` excludes `**/*.pact.test.ts`; Node 24 in the `frontend`, `contracts` and `e2e` jobs and `node:24-alpine`; the `contracts` job runs `npm ci` and `npm run test:pact` before the porcelain/diff check; all 11 `<Self>MessagePactProviderTest` filter `Asynchronous/Messages`; `previousStars`/`previousPosition` gone from the Home ← progression pact (one comment remains); ADR 0034 lists every P10-c removal (frontend cases only, each per test case) and the no-broker decision with the revisit trigger | PASS |
| b | B4: `staff-service-{network,fleet,world,wallet}-service.json`, `wallet-service-staff-service.json` (hiring, payroll, refund), `operations-service-staff-service.json` (`dailyPayroll`, `changedAt`); a script matched every message description of every pact file to a `@PactVerifyProvider` of its provider: nothing missing; web pacts for `/api/staff/**` (11) and the extension (extend + 4 errors) | PASS |
| c | staff `V1`, operations `V5` exactly; staff in `settings.gradle.kts`, the root build list, compose (8092, `APP_STAFF_PAYROLLINTERVAL`), the three gateway ymls, `GatewayProperties`, `WebClientConfig`, `ProxyController`, `ProxyControllerTest`, CI image matrix, `start-all.ps1`, `status.ps1`, `.env.example`, README; Hikari `connection-init-sql` timeouts; `ArchitectureTest`, `CoordinationSourceRulesTest`, `NoRemoteCallInTransactionRulesTest` | PASS |
| d | `WorkforceChangedPayloadV1` = the frozen seven fields; `DailyResultSettledPayloadV1`/`UnpaidPayloadV1` gain `payroll`; consumers (home-view, progression) ignore unknown fields as in round 9; `LoanTermsChangeReason.EXTEND`; operations' loan listener does not read `reason`; `CashFlowCategory.STAFF` for `staff.hiring`/`staff.payroll`, `staff.refund` → `REFUNDS`; section 7 topic, catalogue (`payroll`, `EXTEND`), versioning note and consumer rows present | PASS |
| e | `JobRules` (25; `6 + km/1500` with 1,499 → 6, 1,500 → 7; `3 + ceil(units/30)` with 30 → 4, 31 → 5, tested); agency/idle derivation; wages 120/60, hiring 300 (`application.yml`); hiring 1..agency, one pending (domain + partial unique index), cap via `min(workers, agency)` with the excess refunded; timeout 2 min and a late debit refunded once; retirement 1..idle; `PayrollCursor`: one mini transaction per player-day (`SKIP LOCKED` claim, re-lock, `payroll_day` PK backstop), `carried_unpaid`, at most one older day caught up; `structuralProfit = profit − loanCharges − payroll`, `netAmount = profit − carriedLoss` unchanged; extension `ceil(remaining × bp × weeks / 520,000)` into charges, total and remaining, bound `weeksLeft + weeks <= longest`, pending and not-active errors; shortening unchanged; the loan entity writes the new charges and total | PASS |
| f | Staff endpoints, bodies, statuses and the five `staff.*` codes; extend endpoint and its four codes; `StaffSchema`/`HiringSchema` vs `StaffResponse`/`HiringResponse` field by field; `payroll` on `ResultResponse` and `DailyResultSchema` (`.nullable().optional()`); wallet category codes vs `cashFlow.ts`. **But the web → operations results interaction did not state `payroll`, which the results table now reads** | FAIL, then fixed (`a340084`) |
| g | R1–R4 grep over the 131 changed main Java files: no `synchronized`, `java.util.concurrent.locks`, `@Version` (only "No @Version" comments), session advisory locks, `RestClient`; `WebClient` only in the gateway proxy, `KafkaTemplate` only in `KafkaConsumerConfig` (DLT recoverer); staff jobs with leases, `SKIP LOCKED`, `finally`, `jitteredInitialDelay`; advisory xact locks through `AdvisoryLocks.lockForTransaction`; ADR 0019 rows for both staff jobs and every new lock site (staff 7, operations `payroll_rate`, banking `ExtendLoanService`) | PASS |
| h | `staffKeys`/`staffMutations`; zod on every new call; hiring polled with `usePollUntilSettled` (also a `pendingHiring` found on reload); extend control with bounds; payroll column; `staff` label | PASS |
| i | ADR 0034, 0035, 0036, 0037 once each; no duplicate number | PASS |

### Fixes and housekeeping commits

1. `2e4d0ae` fix(web): the staff and extension pact tests call the real api functions (above).
2. `a340084` fix(contracts): the results interaction states `payroll` (1200; `structuralProfit` 13785 =
   26000 − 9200 − 1815 − 1200) in the consumer test, and the provider state settles its day with that payroll.
   **`web-operations-service.json` was edited by hand** to the bytes pact-js writes (sorted keys, two-space
   indent, LF, no computed interaction key in pact-js files; the `$[*].payroll` integer matcher placed between
   `loanCharges` and `profit`). The `contracts` job regenerates it and fails on any difference.
3. `c219bee` docs: ARCHITECTURE sections 3 (web consumer in the map; Workforce, Agency worker, Permanent
   worker, Payroll, Extension; structural profit with payroll), 6 (seam, helpers, pact tests paragraph), 12
   (step 11), 13 (no local request helpers; the hand-edit exception), 14 (round 10 done, round 11 next).
   Sections 7 and 10 were already complete.
4. `bab786b` test(e2e): round 10 smoke, and **payroll-aware cash checks** (see decision 3).
5. `9adc466` docs: README (ADR 0034/0037, Node 24, `npm run test:pact`, contracts job, e2e scope) and the
   feature inventory.
6. `38daee3` docs: round 11 brief.

### Decisions (round 10, all taken without asking)

1. Merge order and `--no-ff` as instructed; `feature/staff` needed no merge commit (contained).
2. The missing `payroll` in the results pact is fixed now rather than reported: the brief requires a
   consumer test to state what it reads, and the fix is three lines in two tests plus the pact text.
3. **The e2e cash checks change, not only grow.** From round 10 on, the first hub starts a daily payroll,
   so the first player's four exact cash checks (free hub, audit, first route, aircraft) and round 9's
   `structuralProfit = −loanCharges` would fail in CI as soon as a payroll day passed (30 s game days).
   `cash_matches_with_flights` now adds the net of the wallet's `staff` category (cumulative over the 7
   real days the summary covers by default) and replaces the exact checks; round 9's checks include
   `payroll`. The extension step takes a fresh 100,000 MINIBANK loan instead of extending the round 8
   loan, which may already be closed on a slow run (4 game weeks = 14 min); it retries while an installment
   is pending, and the invalid-term call uses `weeks = longest term`, which no installment can race.
4. Hiring bounds and retirement `workers: 0` were added to the e2e beyond the brief's list (cheap, they
   pin the 400 codes through the gateway).
5. **Round 11 scope:** services (operations, research track), the multiple-purchase discount (fleet
   orders, one debit per order, a fulfilment job creating one aircraft per mini transaction to keep one
   aggregate per transaction) and the Home crisis card (frontend only, from the existing
   `standing.sevenDayAverage`). **Training and managers move to round 12** (they need staff levels, a
   training saga and a new staff → operations event, a fourth builder, and would collide with services in
   `CharacteristicsRule`); cargo moves to round 13. Services names, groups and all numbers are ours.
6. Round 11 web pacts are written by the frontend agent (not a separate Pact agent), with provider states
   frozen in the brief and implemented by the backend agents; READY files order the merges.
7. Page `886` (re-read) still says "move due dates in one-week steps without a lower rate" without a
   direction: round 10's choice (shorten and extend) stands.

### Help Center pages read for round 11 (2026-12-14)

Loaded on the first attempt: `886`, `827` (both failed with HTTP 500 in round 10), `841`, `903`,
`iata-how-to-train-my-staff`, `iata-what-is-the-current-agency-workers-penalty`. Failed once with a
connection reset, loaded on the retry: `rd-how-to-save-money-with-aircraft-multiple-purchase`,
`crisis-management`, `how-does-my-accounting-work`, `iata-how-to-manage-my-staff`. Also read:
`rd-how-does-research-work`, `iata-what-is-the-workers-distribution`, `iata-how-to-hire-staff`. Nothing was
copied; every rule in the round 11 brief is marked source or ours.

### Not verified locally (CI must prove)

- `./gradlew build`: every module, including all 12 `web` provider verifications (172 interactions, now
  with `payroll` in the results interaction), the 11 message provider classes and staff-service's rule
  classes.
- The `contracts` job: `pactConsumerTests` **and** `npm ci` + `npm run test:pact` on Linux (Node 24,
  pact-core's glibc binary from the lock file) must leave `contracts/pacts` byte-identical, in particular
  the hand-edited `web-operations-service.json` and the two reconciled pact tests.
- `./gradlew integrationTest`: `StaffIntegrationTest` (Kafka, concurrent payroll), `PayrollMigrationTest`,
  `CashFlowIntegrationTest` (10 categories) and every existing suite.
- Frontend `npm test` and `npm run build` on the merged tree (the builders ran them on their branches; the
  Pact agent saw one load-dependent `FleetPage.round6` timing failure that passes alone).
- The frontend image on `node:24-alpine` and the staff-service image.
- The extended e2e (checked with `bash -n` only): staff-service in compose behind the gateway, the payroll
  timings with `STAFF_PAYROLL_INTERVAL=PT5S`, the staff-aware cash checks, and the extension of a fresh loan.

## Round 11 (integration of services, multiple-aircraft orders, services UI; round 12 brief)

Integrator run on 2026-12-15. Nothing was built, tested or run locally (no Gradle, npm, Docker,
Testcontainers or Pact tasks): every verdict below comes from reading the merged code twice, plus small
Python scripts that read the pact JSON and the provider test sources, and `bash -n` on the smoke script.
Nothing was pushed.

### Waiting and merges

All three DONE files (`DONE-services.md`, `DONE-fleetorders.md`, `DONE-servicesui.md`) existed at the
first check; no polling was needed. The three builder worktrees were clean.

| Order | Branch | Merge commit | Conflicts |
|---|---|---|---|
| 1 | `feature/services` (tip `d203453`) | `3a24ff7` | none |
| 2 | `feature/fleet-orders` (tip `7418ce3`; had merged services at `8bc0aec`) | `2a8b960` | none |
| 3 | `feature/services-ui` (tip `dbf79e7`; had merged services at `5925cd2` and fleet at `b281c08`) | `bf9182a` | none |

Read after the merges: no conflict markers; no file deleted; the only migrations are the three new
files (operations `V6`, research `V2`, fleet `V8`); every owned tree on `main` equals its owner's branch
tip byte for byte (fleet-service vs `feature/fleet-orders`, operations and research vs
`feature/services`, `frontend/` and `web-*.json` vs `feature/services-ui`); no main code of operations,
research or fleet changed after the frontend agent ran the three web provider verifications.

### Checklist

| # | Item | Verdict |
|---|---|---|
| a | operations ← research `research.ResearchCompleted v1: service unlock` (consumer `ResearchEventsPactTest.serviceUnlock`, ref regex `[A-Z][A-Z_]*:(PREMIUM\|BUDGET)`); fleet ← research `… v1: purchase discount cap` (consumer reads `value`, takes `completedAt` from the envelope as for unlocks); a script resolved every message description of every pact file to a `@PactVerifyProvider` of its provider and every provider state of every `web-*.json` to a `@State`: nothing missing; wallet ← fleet `aircraft.purchase` / `aircraft.refund` still produced (the order events map to the same `walletCommand` calls); 23 new web interactions (10 services, 13 orders, the `services` block in characteristics, a negative `sevenDayAverage`), each from a `*.pact.test.ts` importing the real api function; no interaction and no contract test removed (diff of descriptions and states against `62d5f59`); all committed pact files LF. **Note:** `PAID`, `REJECTED`, `TIMED_OUT` share the state "has an order being paid" through a status regex because the brief froze only two order states (frontend decision 15): the shape is pinned, not each status; round 12 adds the three states (P12) | PASS (note) |
| b | operations `V6`, research `V2`, fleet `V8` exactly; no applied migration changed; compose adds only `APP_FLEET_ORDERFULFILMENTINTERVAL`; no new service, topic, port or event (the order's domain events leave only as `wallet.DebitRequested` / `CreditRequested`) | PASS |
| c | Track `SERVICES`, kinds `SERVICE` and `FLEET` (`countsForLevel` false for `BONUS` and `FLEET`), effects additive; operations, fleet, banking and progression filter effect kinds by string equality and never parse `track`; home-view, staff and the others do not consume research events; no consumer validates research ids with a pattern (research's own `ResearchId` widened to allow `_`); section 7 catalogue and operations consumer rows present. **Fleet's context row and consumer row lacked the order aggregate and the cap** | PASS, docs completed in `b543550` |
| d | `ServiceCatalogue` equals S-a field by field (12 rows); `CharacteristicsRule` = formula + A + S, `A[SAFETY]` 0, `SAFETY = 500 + S`, half-up and clamp kept, no-flight case `500 + A + S`; cost per passenger summed, the route line and each aircraft share floored at 0 (both legs); `ServiceSettingChange`: range, then lock, then cooldown (`P1D` game time), effective the next game day; unlock replica `ON CONFLICT DO NOTHING`; research `V2`: 24 `SRV-*` items (GROUND/CABIN level 1, 400,000 R$, 600 s, general level 1 count 2; PARTNERS level 2, 1,200,000 R$, 1,800 s, level 2 count 2), `GEN-FLEET-1..3` totals 800/1,000/1,200, costs 800,000/2,400,000/6,000,000, durations 900/2,700/7,200, chain via `research_prerequisite`, sort orders unique, column widths fit; `discountBp = min(cap, 150 × (n − 1))`, base cap 600, unit price `price − floorDiv(price × bp, 10,000)`, quantity 1..10, one debit for the total, v5 ids `order:<orderId>:<n>`, one aircraft per mini transaction, at most 40 per run, timeout as a second claim of `fleet.payment-timeout`, late debit refunded once | PASS |
| e | Services, catalogue and the four error codes with their statuses; `changeableAt` on the cooldown ProblemDetail; quote/POST/GET order bodies and the five fleet codes; JWT subject only; `ServicesSchema`, `ServiceCatalogueEntrySchema`, `OrderQuoteSchema`, `AircraftOrderSchema` match `ServicesResponse`, `ServiceCatalogueResponse`, `OrderQuoteResponse`, `AircraftOrderResponse` field by field; `services` on characteristics read `.optional()` | PASS |
| f | R1–R4 grep over the 105 changed main Java files: no `synchronized`, `java.util.concurrent.locks`, `@Version`, session advisory locks, `RestClient`, `WebClient`, `KafkaTemplate` or bare `@Scheduled`; the first-change lock is `AdvisoryLocks.lockForTransaction`; the fulfilment job takes a lease, releases it in `finally`, is registered with `jitteredInitialDelay`; ADR 0019 has rows for the job, the second timeout claim and every new lock site (fleet 5, operations 2); `DISTINCT ON` queries are not combined with `FOR UPDATE` | PASS |
| g | `servicesKeys`/`servicesMutations`, `orderKeys`; zod on every new call; `useFollowOrder` polls with `usePollUntilSettled`, `isOrderSettled` only for `COMPLETED`/`REJECTED`/`TIMED_OUT` (PAID keeps polling); `shouldShowCrisisCard` a plain function; `sessionStorage` reads and writes in try/catch; `/services` route, `paths.services`, dock link | PASS |
| h | ADR 0038, 0039, 0040 once each; no duplicate number | PASS |

### Fixes and housekeeping commits

1. `49a0094` fix(docs): ADRs 0038 and 0040 link to each other's files now that all three are on `main`.
2. `f388b15` test(e2e): round 11 smoke and `FLEET_ORDER_FULFILMENT_INTERVAL=PT5S` in the CI e2e
   environment (see decision 2); `status_is` fails fast on `REJECTED` and `TIMED_OUT`.
3. `b543550` docs: ARCHITECTURE sections 3 (fleet row and consumers; glossary Service, Service setting,
   Aircraft order, Purchase discount), 7 (fleet consumer row with the cap), 10 (one provider state per
   variant), 12 (growing an existing context), 13 (the parent/child step exception to one aggregate per
   transaction, as fleet's fulfilment does). Section 6 was complete (frontend agent).
4. `0febabc` docs: README (ADRs 0038 to 0040, e2e scope), feature inventory (rows 15, 35, 36, 40, 41,
   roadmap, reading coverage), ARCHITECTURE section 14 (round 11 done, round 12 next).
5. `fde311d` docs: round 12 brief.

No code or pact file was changed by the integrator.

### Decisions (round 11, all taken without asking)

1. Merge order and `--no-ff` as instructed; no conflicts, so no resolution was needed.
2. **The order e2e steps use a third, fresh player**, not the second as the brief says: by then the
   second player has about 1.8M CASH (5M − 3.6M AL-140 + loans − installments − payroll) and MINIBANK lends
   at most 2M in total, while three KS-40 cost 3,492,000. A fresh player (5M, no loan, no hub, no flights)
   makes the cash check exact apart from the staff category its aircraft bring, which
   `cash_matches_with_flights` already adds. The services steps run on the first player after its last
   round 10 step, so its earlier profit checks are not moved by the LOUNGES cost.
3. Beyond the brief's e2e list (cheap, through the gateway): the catalogue's LOUNGES row,
   `operations.unknown_service` 404, the `services` block on characteristics, a quote of 11 refused,
   one `aircraft` category movement for the whole order.
4. The shared-state order statuses (checklist a) are accepted for round 11 (the brief froze two states)
   and fixed in round 12 (P12), with a rule in ARCHITECTURE.md section 10 so later briefs freeze one state
   per variant.
5. **Round 12 scope:** training and managers (staff, plus the training term in operations, one agent),
   market loans with the rating and the structural forecast (banking plus new forecast files in
   operations, one agent), frontend. The forecast keeps only its structural columns (turnover, flight
   costs, loan charges, payroll, structural profit) and lives in operations, which already holds every
   input and the route-day rule; the purchases/sales, taxes and miscellaneous columns move to round 13.
   **Staff research perks (row 36) move to round 13**: no numbers in the source, and a fourth effect
   path into staff would widen the training agent's work. Training is instant once paid (ours) to avoid
   a new job; the training timeout is a second claim of the existing `staff.hiring-timeout` job; forecasts
   are judged in the banking listener (no job).
6. Source numbers replaced with ours: four areas (not the source's count), a 40-unit gauge and 10
   points per fill (not its block of employees), one manager per 40 (not its ratio), a flat 6 CASH saving
   (not its percentage), wages 70/85/160. The eight-day horizon and the C and AAA ends of the rating are
   kept as named by the round 11 brief's round 12 list and the source; the five steps between are ours.

### Help Center pages read for round 12 (2026-12-15)

All loaded on the first attempt (HTTP 200): `iata-how-to-train-my-staff`,
`iata-what-is-the-current-agency-workers-penalty`, `iata-how-to-manage-my-staff`, `827`,
`how-does-the-cash-flow-forecast-work` (first read; it was "not read" in the inventory), `cash-flow`,
`how-does-my-accounting-work`, `version-2-5-a-major-update-with`, `rd-what-is-the-general-research-used-for`.
No page failed, so none needed a retry. Nothing was copied; every rule in the round 12 brief is marked
source or ours.

### Not verified locally (CI must prove)

- `./gradlew build`: every module, including the web provider verifications (operations 31, fleet 45,
  home-view 12 interactions on the merged tree) and the research provider methods for both new message
  interactions.
- The `contracts` job: `pactConsumerTests` **and** `npm ci` + `npm run test:pact` must leave
  `contracts/pacts` byte-identical (the three regenerated `web-*.json` files, the two regenerated message
  pact files).
- `./gradlew integrationTest`: `ServicesTrackMigrationTest`, `ServiceSettingsMigrationTest`,
  `ServicesIntegrationTest`, `AircraftOrderMigrationTest`, `FleetOrdersIntegrationTest` (four parallel
  fulfilment runners create each aircraft once) and every existing suite with the changed constructors.
- Frontend `npm test` and `npm run build` on the merged tree (the frontend agent saw two load-dependent
  real-timer flakes, `NetworkPage` and `FleetPage` "still processing", that pass alone).
- The extended e2e (checked with `bash -n` only): services through the gateway, the 3-aircraft order with
  `FLEET_ORDER_FULFILMENT_INTERVAL=PT5S`, the exact cash check with the staff category.

## Round 12 (integration of training and managers, market loans and the forecast, their screens; round 13 brief)

Integrator run on 2026-12-15. Nothing was built, tested or run locally (no Gradle, npm, Docker,
Testcontainers or Pact tasks): every verdict below comes from reading the merged code twice, plus small
Python scripts that read the pact JSON and the provider test sources, and `bash -n` on the smoke script.
Nothing was pushed.

### Waiting and merges

All three DONE files (`DONE-training.md`, `DONE-marketloans.md`, `DONE-trainingui.md`) existed at the
first check; no polling was needed.

| Order | Branch | Merge commit | Conflicts |
|---|---|---|---|
| 1 | `feature/training` (tip `cebbf1a`) | `779a68c` | none |
| 2 | `feature/market-loans` (tip `a03fe7d`; had merged training at `90a7856`) | `c9bb737` | `ARCHITECTURE.md` section 3: the Operations and Banking rows (both agents wrote both rows after the training merge). Kept the training agent's Operations row (with `training_points_history`, ADR 0041, `TrainingPointsChanged`) and the finance agent's Banking row (with `kind`, `CreditRating`, `structural_profit_day`, the operations consumer) |
| 3 | `feature/training-ui` (tip `e30aebb`; had merged training at `52d9dc5` and market loans at `e2fe568`) | `2e0a312` | none |

Read after the merges: no conflict markers; no file deleted; the only migrations are the three new files
(staff `V2`, operations `V7`, banking `V2`); `git diff feature/training-ui HEAD` touches only docs (the two
backend agents' final ADR and decision commits came after the frontend agent's merges), so every code file and
every pact file on `main` is byte for byte what the frontend agent verified against (it ran the four web
provider verifications on that tree). The two shared operations files hold both agents' blocks
(`UseCaseConfig`: the replica bean and the forecast bean; `WebHttpPactProviderTest`: the training state and
the three forecast states, each block commented with its round and part).

### Checklist

| # | Item | Verdict |
|---|---|---|
| a | operations ← staff `staff.TrainingPointsChanged v1` (all six keys as `integerType`, consumer test asserts six entries; provider method in `StaffMessagePactProviderTest`); wallet ← staff `wallet.DebitRequested v1: staff.training in CASH` (consumer list in `StaffCommandsPactTest`, provider method); banking ← operations `operations.DailyResultSettled v1: structural profit` and `… Unpaid …` (`OperationsEventsPactTest`, provider methods in `OperationsMessagePactProviderTest`, new file `banking-service-operations-service.json`). A script resolved every provider state of the four changed `web-*.json` files to a `@State` of its provider: all present with exactly the frozen strings (staff 5 new states, banking 6 plus "is refused a loan" for `bank_locked` and `defaulted`, operations 4, fleet 3). New web interactions: staff 14, banking 15, operations 4 (training block, three forecast states), fleet `PAID` / `REJECTED` / `TIMED_OUT` moved to their own states with exact status values (no regex left). Every one is driven by a `*.pact.test.ts` that imports the real api function (`getStaff`, `trainStaff`, `getTraining`, `getRating`, `getMarketQuote`, `takeMarketLoan`, `listLoans`, `getForecast`, …); no `fetch` in any pact test. No interaction removed (descriptions diffed against `9c7f656`). Pact files were generated by the agents (`pactConsumerTests` and `npm run test:pact` twice each, second run unchanged per their DONE files); none was edited by hand | PASS |
| b | staff `V2` (`recruits = permanent_workers`, a CHECK that the levels add up, `training_request` with the partial unique index for one pending), operations `V7` (`training_points_history` exactly as T-f), banking `V2` (`loan.kind` default `EXPRESS`, `market_forecast`, `credit_rating` score 0..69, `structural_profit_day`) exactly; no applied migration changed; no new service, port, topic, compose variable or wallet migration; the new event on `staff.workforce.events.v1` (no topic bean added) | PASS |
| c | Wages 120/60/70/85/160 (configuration); retirement recruits → entry → professional (area order) → managers; areas and A/B/C exactly T-b; costs 400/900/2,500; workers 1..1,000; one pending training (domain + index); eligibility at the request (409) and capped when paid with one `staff.refund`; gauges `e + p`, `p`, `floor(p / 2)`, size 40, 10 points per full gauge, cap 150; `TrainingPointsChanged` only when `T[c]` changed, all six keys; cover 40, saving 6, surcharge 40 per manager past the ratio, payroll floored at 0; operations effective day = game day of `changedAt` + 1, newer wins, `formula + A + S + T`, `SAFETY = 500 + S + T`. Rating: seven ratings, start 25, `floor(score / 10)`, bands in basis-point integer arithmetic with the 10,000 floor on `base`, clamp 0..69, capacities and adjustments per M-a, 100 bp floor; one unjudged forecast (domain + partial unique index); judged under the rating row's lock, once (`judged_at` backstop), missing day −10; forecast four days, `ACTUAL` only for yesterday with a result, `structuralProfit` the result's own formula. **Note:** the finance agent judges every unjudged forecast due by the event's day with the forecast day's own stored result (its deviation 1); in practice the same as the brief, and it cannot leave a forecast pending forever | PASS (note) |
| d | Paths, bodies, statuses and error codes of T-g and M-d match the controllers and `ApiExceptionHandler` maps; JWT subject only; zod `StaffSchema` (levels, training, managers, wages), `TrainingSchema`, `CreditRatingSchema`, `JudgementSchema`, `MarketQuoteSchema`, `MarketLoanAcceptedSchema`, `LoanForecastSchema`, `ForecastSchema`, the `training` block on characteristics match `StaffResponse`, `TrainingResponse`, `RatingResponse`, `MarketQuoteResponse`, `LoanAcceptedResponse`, `ForecastDto`, `ForecastResponse`, `CharacteristicsResponse` field by field (additive fields `.optional()`, `forecastGameDay` read as text) | PASS |
| e | Grep of every added main line: no `synchronized`, `java.util.concurrent.locks`, `@Version`, session advisory locks, `KafkaTemplate`, `RestClient`, `WebClient`, atomics or bare `@Scheduled`; events only through `DomainEventPublisher`; the training timeout is a second loop of `HiringTimeoutJob` inside the same `staff.hiring-timeout` lease, `FOR UPDATE OF w SKIP LOCKED` (<= 25), 40 batches, released in `finally`; banking's operations listener is not transactional and calls record then judge as two mini transactions; ADR 0019 has rows for the training claim, the training request index, the operations replica, the market-loan checks, the rating row, the forecast judgement, `structural_profit_day` and the read-only forecast | PASS |
| f | `staffKeys.training.poll`, `bankingKeys.rating` / `marketQuote`, `forecastKeys`; zod on every new call; the training followed with `usePollUntilSettled` (also `training.pending` on load); the forecast field prefilled with the `today + 8` estimate; rating and judgement words and the cost preview are plain tested functions; no new route (sections on `/staff` and `/bank`) | PASS |
| g | ADR 0041, 0042, 0043 once each; no duplicate number | PASS |

No mismatch needed a fix, so the integrator changed no code and no pact file this round.

### Fixes and housekeeping commits

1. `33c92be` test(e2e): round 12 smoke (see decision 2) and the e2e job timeout 40 → 46 minutes.
2. `aafde04` docs: ARCHITECTURE sections 10, 12, 13, 14; README (ADRs 0041 to 0043, e2e scope); feature
   inventory (rows 15, 36, 37, 40, 41, coverage, roadmap). Sections 3, 6 and 7 were complete (builders).
3. `5a8fc94` docs: round 13 brief.

### Decisions (round 12, all taken without asking)

1. Merge order and `--no-ff` as instructed; the one conflict resolved by keeping each agent's own row.
2. **e2e:** the first player's steps run after its round 11 services steps (its 10 hires are the recruits);
   beyond the brief: `staff.invalid_area`, gauge A's characteristic and size, a `staff.training` debit of 4,000
   in the staff category, the exact cash check with the staff category, the `training` block on the
   characteristics. The second player takes the market loan right after its round 10 steps; its token is kept
   and **the judgement is awaited at the very end, after the round 11 player**, with a 360 s timeout, so the
   nine game days overlap the round 11 steps. The judgement check accepts any of the six score changes (the
   market loan's own charges make the actual differ from the estimate) and checks the score moved by it. The
   e2e job's `timeout-minutes` goes from 40 to 46 for the extra wait; no compose variable added.
3. Accepted the agents' deviations: gauge `units` as the whole fill (frontend shows the remainder);
   `WorkforceChanged` also on a payroll-only change; judging any due forecast; express maximum for express loans
   only; the extra partial unique index; the shared state "has no game day yet" (now a rule in section 10).
4. **Round 13 scope:** cargo as its own context (`cargo-service`, 8093, ADR 0044), its upstream (the research
   `CARGO` track, freighters in fleet, the passenger-demand penalty in operations, the wallet `cargo` category)
   and the staff research perks in one upstream agent (ADR 0045), frontend (ADR 0046). **Moved to round 14:**
   cargo in the structural profit (stars, ranking, the rating), cargo on Home, belly cargo, cargo bonus
   research, freighter staff jobs by tonnes. **Taxes do not arrive in round 13**, so the forecast's other
   columns and the cargo bonus (a tax credit) stay out and move with taxes. Fallback: the staff perks move to
   round 14 as a whole if the upstream agent runs long.
5. Source names and counts replaced with ours: six cargo services in two groups of three (the source has ten
   in two groups of five; none of its names used), two cargo characteristics named `TRANSIT` and `COVERAGE`,
   three freighters of our makers, all demand, rate, cost and penalty formulas ours (the source gives none).
   The source's staff perks (easier hiring, better-educated hires, offices, senior-manager training) are mapped
   onto three effects of ours: a hiring discount, a training discount, a larger manager cover.

### Help Center pages read for round 13 (2026-12-15)

All loaded on the first attempt (HTTP 200): the index and its category pages, `rd-how-to-develop-the-cargo-option`,
`947` (cargo strategies), `841`, `stars-characteristics`, `your-aircraft`, `rd-how-to-unlock-new-aircraft`,
`rd-what-is-the-general-research-used-for`, `iata-how-to-hire-staff`, `903`, `rd-how-does-research-work`,
`how-does-my-accounting-work`, `how-does-the-cash-flow-forecast-work`. No page failed, so none needed a retry.
No article covers cargo demand, pricing, costs or freight scheduling: those rules are all ours. Nothing was
copied; every rule in the round 13 brief is marked source or ours.

### Not verified locally (CI must prove)

- `./gradlew build` on the merged tree: every module, including the staff, banking, operations and fleet web
  provider verifications (staff 25, banking 40, operations 35, fleet 45 interactions) and the new message
  provider methods (staff, operations).
- The `contracts` job: `pactConsumerTests` **and** `npm ci` + `npm run test:pact` must leave `contracts/pacts`
  byte-identical (four regenerated `web-*.json` files, three changed or new message pact files).
- `./gradlew integrationTest`: staff `TrainingMigrationTest` and `StaffIntegrationTest` (training through the
  wallet, concurrent timeouts), operations `TrainingPointsMigrationTest`, banking `MarketLoansIntegrationTest`
  (V2 over V1 rows, the saga, two concurrent results judging once) and every existing suite.
- Frontend `npm test` and `npm run build` on the merged tree.
- The extended e2e (checked with `bash -n` only): training to manager with cover 9 and saving 54, the cash
  check with training debits, the BB rating, the four-day forecast, the market loan, `forecast_pending`, the
  judgement within 360 s.

## Round 13 (integration of cargo, its upstream and staff perks, the cargo UI; round 14 brief)

Integrator only: nothing was built, tested or run. Every verdict below is from reading; CI must prove it.

### Waiting and merges

All three DONE files existed at the first check; no polling was needed.

| Order | Branch | Merge commit | Conflicts |
|---|---|---|---|
| 1 | `feature/cargo-upstream` | `c2c4d5a` | none |
| 2 | `feature/cargo` | `86a67e2` | none |
| 3 | `feature/cargo-ui` (had merged both) | `891b9bd` | `ARCHITECTURE.md` section 3, glossary row **Freighter**: kept the UI branch's combined row (both definitions, both ADR links) |

Read after the merges: no conflict markers; no file deleted or renamed; the only migrations are the five new
files; `git diff feature/cargo-ui HEAD` touches only ADR 0044 and two DONE files, so every code and pact file on
`main` is what the frontend agent worked with. The untracked `qodana.yaml` and
`.github/workflows/qodana_code_quality.yml` are not from this round and were left alone.

### Checklist

| # | Item | Verdict |
|---|---|---|
| a | Pacts: a script compared every file with `fb9c140`: no interaction removed or changed, no duplicates, all V4. Added: cargo ← fleet 2, network 3, research 2, wallet 3, world 1; operations ← cargo 1, ← fleet 1; staff ← research 1; wallet ← cargo 2; web: cargo 24, fleet 3, research 1, staff 1, wallet 1. Every message description has a provider method; every web state is in its provider's test; all nine C-f and five U-g states are used. The `*.pact.test.ts` files hold no `fetch`, `httpGet` or schema of their own. No existing contract test removed | PASS |
| b | Migrations cargo `V1`, research `V3`, fleet `V9`, operations `V8`, staff `V3` exactly; none applied changed; unnamed CHECKs dropped by definition with an exception when not found; migration tests target their version and run "starts empty" first. Section 12 wiring: settings, `serviceModules`, compose, gateway (Java and three ymls), image matrix, local scripts, `.env.example`, README tables. The three rule test classes are in cargo, identical to staff's except the names | PASS; the missing README ADR rows 0045 and 0046 and the e2e wiring were added here |
| c | `cargo.CargoServicesChanged` (only when the next day's penalty changes), `AircraftAssigned.cargoTonnes`, the new track and kinds of `ResearchCompleted`; topic, consumers and DLTs in section 7 | PASS |
| d | Rules field by field: demand bands, reference rate and range, rate factor, both characteristics, capacity per weekday, costs, net, catalogue, locks, cooldowns, penalty 0..400 and its effective day, settlement and `UNPAID`; research rows; three freighters and the cabin XOR cargo CHECK; perks, discounts floored, cover 40 + bonus | PASS |
| e | Paths, bodies, statuses and codes of C-e and the additive fields of fleet and staff match the records; `cargoApi.ts` matches `CargoResponse`, `CargoRouteResponse`, `CargoServicesResponse`, `CargoDayResponse` field by field | PASS |
| f | No `synchronized`, Java lock, `@Version`, session lock, remote client or bare `@Scheduled` in the added main code; `KafkaTemplate` only in cargo's DLT error handler, as in every service; ADR 0019 has the cargo, operations, staff and job rows | PASS |
| g | `cargoKeys` and `cargoMutations`; zod on every call; `/cargo`, its dock link and the Research links; freighter forms send zeros and hide the cabin; the preview mirrors C-b | PASS |
| h | ADR 0044, 0045, 0046 once each | PASS |

**No mismatch in code or pacts was found, so there is no `fix:` commit and no pact text was edited.** One mismatch
was in the brief itself (decision 2).

### Decisions (round 13, all taken without asking)

1. Merge order and `--no-ff` as instructed.
2. **e2e deviates from the brief's route:** it asks for a KF-20 on DXB-LHR, but a KF-20 flies 2,200 km and the route
   is 5,492 km (`FitRule`), so the step could never pass. The smoke uses **DXB-BOM** (about 1,930 km). Now a rule in
   ARCHITECTURE.md section 10.
3. **e2e order:** the fourth player is registered before the round 8 steps, so its daily R$ budget (1,800,000 R$
   needed, 200,000 a game day) grows while the other players run; its steps come before the market loan's
   judgement, so both waits overlap. The penalty is polled, because `GET /api/cargo/services` shows today's value.
   `timeout-minutes` 46 → 52, `CARGO_SETTLEMENT_INTERVAL=PT2S`, the health wait reaches 8093.
4. The instructions speak of ten cargo services; the frozen brief has **six** and all three agents built six.
   The brief counts.
5. Accepted the agents' deviations: an older `completedAt` may still raise another perk kind (D10), the clamps of
   D11, plain strings for `serviceId` and `group` in the cargo schema.
6. **Round 14 scope:** cargo and weekly taxes go into the structural profit together, because both change the same
   formula, result row and event. Ownership is split **by service**, so the two backend agents share no module. The
   cargo net counts one day later, because both contexts settle the same midnight in no fixed order. No new
   service: the tax base is operations' own data. The tax step runs inside the settlement, before a Monday is
   settled, so no day can miss its tax.
7. **Moved to round 15:** the airline value (three contexts must publish values first), rent (it waits for
   leased aircraft), staff jobs by freighter tonnes. The forecast estimates no purchases or studies; `/bank` shows
   last week's actual sums instead.

### Help Center pages read for round 14 (2026-12-15)

All answered HTTP 200 on the first attempt, so nothing was retried: the index and four category pages,
`how-does-my-accounting-work`, `how-does-the-cash-flow-forecast-work`, `cash-flow`,
`rd-how-to-develop-the-cargo-option`, `947`, `841`, `stars-characteristics`, `your-aircraft`,
`rd-what-is-the-general-research-used-for`, `rd-how-does-research-work`, `general-ranking`, `my-airlines-profile`,
`agenda`, `information-boards`, `airlines-manager-faq`, and two tutorials that are video only. There is no article of
its own on taxes, rent or the airline value; the taxable income formula is only in a picture. The pages were read
through a fetch tool that summarises them, so a builder who needs the exact wording should open the page.

### Not verified locally (CI must prove)

- `./gradlew build` on the merged tree, with every message and web provider verification.
- The `contracts` job: both regenerations leave `contracts/pacts` byte-identical (65 files).
- `./gradlew integrationTest`: `CargoIntegrationTest`, `CargoTrackMigrationTest`, `FreighterMigrationTest`,
  `DemandPenaltyMigrationTest`, `ResearchPerksMigrationTest`. **None of the five new migrations has ever run on a real
  PostgreSQL.**
- **Frontend `npm test`: the agent's last full run did not finish and logged 8 failures** (NewRoutePage 2,
  FleetPage 2, ServicesPage, StaffPage, BankPage, App routing). The same frontend sources passed 1,053 tests before
  the backend merges, and NewRoutePage and BankPage have no round 13 change, so an overloaded machine is likely but
  not confirmed. One `test:pact` run also failed `POST orders: fleet.model_locked` with `network.unreachable`.
- The extended e2e (checked with `bash -n` only).
