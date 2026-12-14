# Brief: round 10: pacts for the frontend; staff and payroll; loan term extension

> Status: **brief, not implemented.** Frozen contract for round 10, written by the round 9 integrator
> on 2026-12-14. Three builders plus the integrator. The integrator checks the merged code against this
> file.
>
> Read first: `ARCHITECTURE.md` (sections 3, 5, 6, 7, 10, 12, 13), ADR 0018 and 0019 (outbox,
> coordination), 0027 (banking), 0030 and 0031 (progression, structural profit), 0033 (Pact), and
> `docs/next/round-9-brief.md` (P-a to P-g, still in force).

## Frozen numbers (read this table first)

| Item | Value |
|---|---|
| ADR frontend pacts, broker decision, first replacements | **0034** (`0034-frontend-pacts-and-broker.md`), Pact agent |
| ADR staff context | **0035** (`0035-staff-context.md`), staff agent |
| ADR payroll in the structural profit, loan term extension, wallet `staff` category | **0036** (`0036-payroll-and-loan-extension.md`), staff agent |
| ADR frontend staff and loan extension | **0037** (`0037-frontend-staff-and-loan-extension.md`), frontend agent |
| staff-service | port **8092**, schema `staff`, gateway `/api/staff/**`, `V1__create_staff.sql` |
| operations migration | `V5__payroll.sql` |
| other migrations | none (wallet, banking, research, fleet, network, world, player, progression, home-view, auth) |
| new topic | `staff.workforce.events.v1`, key `playerId` |
| new event | `staff.WorkforceChanged` v1 |
| changed events (additive, still v1) | `operations.DailyResultSettled` and `operations.DailyResultUnpaid` gain `payroll`; `banking.LoanTermsChanged` gains the `reason` value `EXTEND` |
| new wallet reasons | `staff.hiring`, `staff.payroll` (category `staff`), `staff.refund` (category `refunds`) |
| pact files | `contracts/pacts/<consumer>-<provider>.json`; the frontend is consumer **`web`**: `web-<service>.json` |
| pact-js | `@pact-foundation/pact` **17.1.4** (npm `latest` on 2026-12-14; `engines.node >= 22`), `PactV4`, spec V4 |
| Node | **24** in CI (`frontend`, `contracts`, `e2e`) and `node:24-alpine` in `frontend/web/Dockerfile` (round 9's brief said CI was on 24; it was on 20) |
| next free numbers after this round | ADR 0038, port 8093 |

---

## Sources (Help Center re-read on 2026-12-14)

Playrion's *Airlines Manager* Help Center (English), `https://help.airlines-manager.com/knowledge-base/<slug>/?lang=en`.
Everything here is in our own words. **No text, numbers, names or visuals are copied.** Where the
source gives a number we use a different number of our own. Every rule below is marked **(source)**
or **(ours)**.

**Pages that failed this time:** `886` (banks and express loans) and `827` (financial-markets loans)
both answered HTTP 500. For them we rely on the round 8 and round 9 readings (round 8 and round 9
briefs); see B2 for what that means for loan extension.

| Page | Loaded | What we take (our words) |
|---|---|---|
| `iata-how-to-manage-my-staff` | yes | Every hub, route and aircraft bought brings staff with it; staff can be agency workers, permanent recruits, or trained employees. Training exists (many courses) and staff research unlocks more. No numbers. |
| `iata-how-to-hire-staff` | yes | Agency workers arrive automatically with each asset, more for bigger (long-haul) aircraft. They are expensive; converting them into permanent staff is a one-off payment that saves money every day. A slider picks how many to convert, at most the number of agency workers. |
| `iata-how-to-train-my-staff` | yes | Recruits must be trained before they give bonuses; training areas each touch three characteristics; trained staff can be trained further or retired. Staff left without an asset (after a sale) are **idle**: still paid, no bonus; retire them or buy an asset. Idle agency workers leave by themselves. |
| `iata-what-is-the-workers-distribution` | yes | A screen shows jobs per hub, route and aircraft. A hub takes any number of routes and aircraft, but each new asset at a busy hub brings more staff; assets also add a few jobs at other hubs. Grounded aircraft still cost wages. |
| `iata-what-is-the-current-agency-workers-penalty` | yes | A salary grid by staff level; the "agency penalty" is the share of the payroll saved by hiring everyone permanently; bonuses counted per block of employees by level; managers cover a number of employees each and lower their cost. |
| `how-does-my-accounting-work` | yes | The structural profit of a day is the day's revenue minus **payroll** and maintenance minus one seventh of each weekly charge (rent, loan repayments, alliance tax, the last tax). Its 7-day average sets stars and ranking. Weekly charges are debited on the contract's weekday. Taxes in brackets, debited weekly. |
| `how-does-the-cash-flow-forecast-work` | yes | A forecast of today's and the next days' movements by column: turnover, flight costs, marketing (audits), loans, purchases and sales, miscellaneous (payroll among others), total. Estimates only. No formulas. |
| `cash-flow` | yes | A short statement of the last two days' money movements, with an option to group the day's flights into one line. |
| `crisis-management` | yes | Recovery advice, not a mechanic: one coherent strategy, audit routes and match capacity to demand, borrow, keep expanding with audits, do checks early, hire agency workers permanently, use the Lab. |
| `841` (adapt my services) | yes | Passenger services in four groups of five, cargo services in two groups of five; each service has five settings, the middle one neutral, the outer ones specialised; locked settings come from research; effects shown on hover. No numbers. |
| `903` (services research) | yes | Research unlocks service settings in two levels (the second a better version); two researches per service with different specialisations; bonus researches give characteristic points directly. No numbers. |
| `947`, `rd-how-to-develop-the-cargo-option` | yes | General research opens cargo; cargo research unlocks freight aircraft and cargo services; cargo can be a side income or the whole business (losing passenger demand); some specialised cargo services cost passenger demand; a cargo tax credit exists. No numbers. |
| `rd-how-to-save-money-with-aircraft-multiple-purchase` | yes | Buying several aircraft at once gives a discount growing one point per extra aircraft up to a cap; research raises the cap, not the step. |
| `what-is-the-lab-used-for` | yes | The Lab converts unused research currency within an amount range; paying a bonus currency improves the rate. |
| `rd-what-is-the-general-research-used-for` | yes | General research levels hold bank, laboratory, marketing teams, marketing offices and staff researches; staff research makes hiring easier and adds staff perks. |

---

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
- **New contracts have pacts** (round 9 P-e, extended in Part 1 to the frontend): every new or changed
  event, service-to-service call and **frontend-to-backend endpoint** ships in the same round with its
  consumer pact and provider verification. A consumer test states only what it reads; one interaction
  per variant and per nullable field the consumer reads; fixed examples only.
- New migrations use the frozen numbers; never edit an applied one. Every event goes into
  ARCHITECTURE.md section 7 (context table, topics, catalogue, consumers).

---

# Part 1. Pacts for the frontend (Pact agent, ADR 0034)

## P10-a. Consumer `web` with pact-js

- **Dependency:** `@pact-foundation/pact` 17.1.4 as a dev dependency in `frontend/web/package.json`
  (lock file regenerated). It needs Node >= 22: CI's `frontend`, `contracts` and `e2e` jobs move to
  `node-version: '24'` and `frontend/web/Dockerfile` to `node:24-alpine` (pact-core ships linux
  glibc and musl x64 binaries, so `npm ci` works in both).
- **One test file per api module:** `src/features/<f>/api/<module>.pact.test.ts` (auth, banking,
  fleet, home, network + world, operations, profile, progression, research, wallet), each starting
  with `// @vitest-environment node`. Each builds
  `new PactV4({ consumer: "web", provider: "<service>", dir: <repo>/contracts/pacts, spec: SpecificationVersion.SPECIFICATION_VERSION_V4, logLevel: "warn" })`
  and calls the **real** api function (e.g. `getStanding()`), so the request is the one the app sends
  and the response is parsed by the **real zod schema**. The test asserts the parsed value.
- **Base URL seam (the only main-code change of this agent):** `shared/api/httpClient.ts` reads the
  base URL through a function, with `setApiBaseUrlForTests(url)` exported from
  `shared/api/testing.ts` (default unchanged: `VITE_API_BASE_URL ?? "/api"`). Tests set it to
  `${mockserver.url}/api`. The pact path is the gateway path the provider receives (`/api/...`).
- **Auth:** requests carry `Authorization` matched by `regex("Bearer [A-Za-z0-9._-]+", "Bearer pact.token")`.
  Provider state `"player <uuid> is logged in"` (one fixed uuid per file).
- **Interactions:** per endpoint the success shape the screen reads, and each error the api module
  maps (409/400 with `code`), and each nullable block the screen reads (`": <field> null"`). Arrays use
  `eachLike(…, 1)` or an explicit empty array. No `datetime` matcher exists in V3/V4: use `regex` or
  `timestamp` with a fixed example.
- **Files:** `npm run test:pact` (new script) first deletes `contracts/pacts/web-*.json` (a small node
  script in `scripts/`), then runs `vitest run --config vitest.pact.config.ts` (only
  `*.pact.test.ts`). `npm test` **excludes** `*.pact.test.ts` (they write into the source tree).
  pact-js does not document merge vs overwrite; deleting first makes the run reproducible.
- **CI drift check:** the `contracts` job gains `actions/setup-node` (24), `npm ci` in
  `frontend/web` and `npm run test:pact` before the existing `git status --porcelain` / `git diff
  --exit-code` on `contracts/pacts`.

## P10-b. Provider verification in every service's web slice

- One class per service: `src/test/java/.../contract/pact/WebHttpPactProviderTest.java`, tag
  `pact-provider`, `@Provider("<service>")`, `@PactFolder(PactDirs.FROM_SERVICE)`,
  `@PactFilter(value = "Synchronous/HTTP", filter = InteractionFilter.ByInteractionType.class)`,
  `@WebMvcTest(<controllers>)` with `PactVerificationInvocationContextProvider` (the junit5spring
  page says `PactVerificationSpringProvider` does not work with `@WebMvcTest`), `MockMvcTestTarget`,
  `@MockBean` use-case and query ports, a mocked `JwtDecoder` returning a `Jwt` whose subject is the
  state's player, and `@State` methods that stub the ports.
- **Every existing message provider class** (`<Self>MessagePactProviderTest`) gets
  `@PactFilter(value = "Asynchronous/Messages", …)` if it does not have it yet, because
  `web-<service>.json` now names the same provider. `WorldHttpPactProviderTest` already filters HTTP
  and gains the states of the `web` interactions.
- The gateway still has no pact (round 9 P-d).

## P10-c. First replacements of hand-written contract tests (round 9 P-f)

- The Pact agent lists every hand-written contract test in ADR 0034 (test, the variants it covers, the
  pact interactions that cover them, verdict). A test is removed **only** when every variant is an
  interaction, in its own commit whose message names those interactions. Domain, application and
  web-slice tests are not contract tests and stay. `OutboxDomainEventPublisherTest` stays (it pins
  fields no consumer reads). Frontend schema tests stay for variants no pact covers (invalid input).
- **Clean-up from round 9:** `home-view-service-progression-service.json` carries
  `previousStars`/`previousPosition` (and their null variants), which Home does not read
  (progression agent D32, round 9 brief P-c "only fields the consumer reads"). Remove them from
  `ProgressionEventsPactTest` and regenerate.

## P10-d. Pact Broker: **no, not in round 10** (decided)

Reasons: (1) consumers and providers live in one repository and are built, verified and released
from the same commit, so the broker's main product, the `can-i-deploy` matrix across independently
versioned pacticipants, would always answer about one version; (2) git already versions the pact
files and the `contracts` job already fails on drift; (3) a broker is one more stateful service
(`pactfoundation/pact-broker` with PostgreSQL) plus credentials in CI, against our "no new secrets"
rule; (4) pending/WIP pacts solve a cross-team timing problem we do not have, because a consumer and
its provider change in the same branch. **Revisit** when any service gets its own release pipeline or
environment: then publish from CI, record deployments, and gate each deploy with `can-i-deploy`.
Recorded in ADR 0034 with this list.

---

# Part 2. Staff and payroll (staff agent, ADR 0035 and 0036)

## A. Staff context

| Item | Value |
|---|---|
| Service | `services/staff-service`, package `com.airlinemanager.staff`, port 8092, schema `staff` |
| Owns topic | `staff.workforce.events.v1`, key `playerId` |
| Consumes (group `staff-service`) | `network.hub.events.v1` (`HubOpened`), `network.route.events.v1` (`RouteOpened`, `RouteClosed`), `fleet.aircraft.events.v1` (`AircraftDelivered`, `AircraftSold`), `world.world.events.v1` (`GameWorldStarted`), `wallet.wallet.events.v1` (answers to its own requests) |
| Sends | `wallet.DebitRequested` (`staff.hiring`, `staff.payroll`), `wallet.CreditRequested` (`staff.refund`) |

### Jobs per asset (source: every asset brings staff, bigger aircraft more; numbers ours)

- Hub: **25** jobs. Route: **6 + floor(distanceKm / 1,500)**. Aircraft (on `AircraftDelivered`):
  **3 + ceil(cabinUnits / 30)**, `cabinUnits = economy + 2 × business + 3 × first`.
- `RouteClosed` and `AircraftSold` remove the asset's jobs; hubs never close. Replica `staffed_asset
  (player_id, kind, asset_id, jobs)` PK `(kind, asset_id)`, insert `ON CONFLICT DO NOTHING`, a closed
  or sold asset leaves a tombstone so a late open is ignored.
- (ours, not in round 10) the source's "busier hubs bring more staff per asset" and "jobs at other
  hubs" are not modelled.

### Workforce (aggregate `Workforce(playerId)`)

- `jobs` = Σ jobs of the player's assets; `permanent` (starts 0); **agency = max(0, jobs − permanent)**
  (source: agency workers fill whatever permanent staff do not, idle agency workers leave by
  themselves); **idle = max(0, permanent − jobs)** (source: idle permanent staff are still paid).
- Wages per worker and game day (ours): agency **120**, permanent **60** CASH; hiring one-off
  **300** CASH per worker (`app.staff.wages.*`). `dailyPayroll = agency × 120 + permanent × 60`.
- **Hire** (source: convert agency workers into permanent staff for a one-off cost):
  `POST /api/staff/hiring { workers }`, `1 <= workers <= agency`, one pending hiring per player;
  `DebitRequested` `staff.hiring` for `workers × 300`; on `WalletDebited` permanent += workers (capped
  at the then-current jobs: any excess is refunded with `staff.refund`); on `WalletDebitRejected`
  nothing changes. Payment timeout as banking's (2 min real time, then `TIMED_OUT`, a late debit is
  refunded with `staff.refund`).
- **Retire** (source: retire idle staff to save wages; ours: free and immediate):
  `POST /api/staff/retirement { workers }`, `1 <= workers <= idle`.
- Every change of `jobs`, `permanent` or the wages publishes `staff.WorkforceChanged`.
- First insert under advisory xact lock `staff.workforce:<playerId>`, later `PESSIMISTIC_WRITE`.

### Daily payroll (source: payroll is a daily cost inside the structural profit; numbers ours)

- Job `staff.payroll` (lease, 30 s, `app.staff.payroll-interval`): `payroll_cursor(player_id PK,
  last_paid_game_day, carried_unpaid)` `FOR UPDATE SKIP LOCKED LIMIT 25` for players behind the last
  complete game day; one mini transaction per player and day: `amount = dailyPayroll` (as stored at
  that moment) `+ carried_unpaid`, `DebitRequested` `staff.payroll` when `amount > 0`; at most one day
  caught up per run, older days skipped and logged (like operations' settlement).
- `WalletDebitRejected` on a payroll request: the amount is carried into the next day's request
  (`carried_unpaid`); nothing else happens in round 10 (no strike, no penalty: ours).
- Cursor row created with the workforce (first asset).

### Events (frozen, `staff.workforce.events.v1`, key `playerId`)

| Event | Payload v1 |
|---|---|
| `staff.WorkforceChanged` | `playerId`, `jobs`, `agencyWorkers`, `permanentWorkers`, `idleWorkers`, `dailyPayroll` (long, CASH), `changedAt` (ISO instant) |

### HTTP API (player from the JWT)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/staff` | `{ jobs, agencyWorkers, permanentWorkers, idleWorkers, dailyPayroll, wages: { agencyPerDay, permanentPerDay, hiringCost }, byAsset: { hubs, routes, aircraft }, pendingHiring: { requestId, workers, cost } \| null }`; before the first asset all zeros and `pendingHiring null` |
| `POST` | `/api/staff/hiring` `{ workers }` | `202 { requestId, workers, cost, status: "PAYMENT_PENDING" }`; `staff.invalid_workers` 400, `staff.not_enough_agency_workers` 409, `staff.hiring_pending` 409 |
| `GET` | `/api/staff/hiring/{requestId}` | `{ requestId, workers, cost, status: PAYMENT_PENDING \| HIRED \| REJECTED \| TIMED_OUT }`; `staff.hiring_not_found` 404 |
| `POST` | `/api/staff/retirement` `{ workers }` | `200` with the `GET /api/staff` body; `staff.invalid_workers` 400, `staff.not_enough_idle_workers` 409 |

## B. Upstream (staff agent, ADR 0036)

### B1. Payroll in the structural profit (Operations, `V5`)

- (source) the day's payroll is subtracted in the structural profit. (ours) Operations replicates
  `staff.WorkforceChanged` into `payroll_rate(player_id PK, daily_payroll, changed_at)` (newer
  `changedAt` wins; insert `ON CONFLICT DO NOTHING`, then `PESSIMISTIC_WRITE`), and at settlement
  stores `payroll` on the daily result (`daily_result.payroll`, default 0), read in the settlement
  transaction like `loanCharges`.
- `structuralProfit = revenue − costs − loanCharges − payroll`. **Versioning decision:** this is an
  additive change of v1, not a breaking one: `structuralProfit` was introduced as "the day's
  structural profit" (the number stars follow), consumers treat it as one opaque amount, and no
  consumer code or pact changes; section 7 records its components per round. `profit` keeps its round
  7 meaning. The wallet movement of the settlement is unchanged (payroll is paid by staff's own job).
- `DailyResultSettled` / `DailyResultUnpaid` gain `payroll` (long); `GET /api/operations/results`
  days gain `payroll`.

### B2. Loan term extension (Banking, no migration). Decision: **offer extension, keep shortening**

- Evidence: the round 8 reading of page `886` recorded shortening in one-week steps; the round 9
  reading recorded extension in one-week steps without a lower rate; the page failed on 2026-12-14.
  Both readings agree on "one-week steps" and "the rate is not lowered". (ours) We offer both
  directions: shortening (built in round 8, unchanged) and extension.
- `POST /api/banking/loans/{loanId}/extend { weeks }`: loan `ACTIVE`, no payment pending,
  `weeks >= 1`, `weeksLeft + weeks <=` the bank's longest term. Extra charges (ours: the rate keeps
  running on the extra weeks) = `ceil(remaining × annualRateBp × weeks / (52 × 10,000))`, added to
  `charges`, `total` and `remaining`; `weeklyPayment = ceil(remaining / weeksLeft)`;
  `LoanTermsChanged` with `reason` **`EXTEND`** (new value, additive; no consumer reads `reason`).
  Response `200` with the loan detail body (as `shorten`). Errors: `banking.loan_not_active` 409,
  `banking.payment_pending` 409, `banking.invalid_term` 400 (weeks < 1 or beyond the longest term),
  `banking.loan_not_found` 404.

### B3. Wallet

- `CashFlowCategory`: new category `staff` for `staff.hiring` and `staff.payroll`; `staff.refund`
  falls under `refunds` by the existing suffix rule. No migration. The wallet consumes the staff
  commands through the existing command listener (pact `wallet-service-staff-service.json`).

### B4. Pacts of this part (staff agent, using `libs/contract-testing`)

| Consumer ← provider | Interactions |
|---|---|
| staff ← network | `network.HubOpened v1`, `network.RouteOpened v1` (`distanceKm`), `network.RouteClosed v1` |
| staff ← fleet | `fleet.AircraftDelivered v1` (seats), `fleet.AircraftSold v1` |
| staff ← world | `world.GameWorldStarted v1` |
| staff ← wallet | `wallet.WalletDebited v1`, `wallet.WalletDebitRejected v1`, `wallet.WalletCredited v1` |
| wallet ← staff | `wallet.DebitRequested v1: staff.hiring in CASH`, `…: staff.payroll in CASH`, `wallet.CreditRequested v1: staff.refund in CASH` |
| operations ← staff | `staff.WorkforceChanged v1` (`dailyPayroll`, `changedAt`) |

Provider verifications: `StaffMessagePactProviderTest` (new) and the existing network, fleet, world,
wallet provider classes (methods added for any new description).

---

# Part 3. Frontend (frontend agent, ADR 0037)

- **`/staff`** (`features/staff`, dock link "Staff", `paths.staff`, route in `App.tsx`): jobs by asset
  kind, agency / permanent / idle counts, daily payroll with the share the agency workers cost
  ("saved per day if all were permanent" as a plain tested function), a hire control (slider or
  number 1..agency, cost shown, confirm), polled with `usePollUntilSettled` on
  `GET /api/staff/hiring/{requestId}` until `HIRED`/`REJECTED`/`TIMED_OUT`, a retire control
  (1..idle), errors mapped to words. Keys `staffKeys`; a hire or retirement invalidates the staff
  read model and Home.
- **`/bank`:** an "extend by n weeks" control beside "shorten" (1..the longest term minus weeks left),
  the four errors mapped to words, invalidates the loan list and the loan.
- **Operations results:** a `payroll` column when present (optional, nullable).
- **Cash flow:** the category `staff` gets its label.
- zod for every new response; additive fields `.optional()`; no pact files written by this agent (the
  Pact agent writes the `web` pacts for these endpoints, see Order).

---

## Ownership (disjoint)

| Agent | Branch | Owns |
|---|---|---|
| **Pact agent** | `feature/pact-web` | `frontend/web/package.json`, `package-lock.json`, `vitest.pact.config.ts`, `vite.config.ts` (test exclude only), `Dockerfile`, `src/shared/api/httpClient.ts` + `src/shared/api/testing.ts` (the seam), every `src/**/*.pact.test.ts`, `src/shared/testing/pact/**`; `scripts/clean-web-pacts.mjs`; `contracts/**` (including the round 9 clean-up); every `src/test/java/**/contract/pact/WebHttpPactProviderTest.java` and the `@PactFilter` lines of the existing provider classes; removals under P10-c; `.github/workflows/ci.yml` (`contracts` job, Node 24 in all jobs); ADR 0034; ARCHITECTURE.md sections 10 and 13; `docs/decisions/agent-pactweb.md`, `DONE-pactweb.md`. |
| **Staff agent** | `feature/staff` | `services/staff-service/**` and its wiring (settings, root build list, compose, gateway Java and three ymls, CI image matrix, `scripts/local`, `.env.example`, README); `services/operations-service/src/main/**` and its non-pact tests (`V5`, B1); `services/banking-service/src/main/**` and its non-pact tests (B2); `services/wallet-service/src/main/**` `CashFlowCategory` and its test (B3); the message pacts of B4 in the `contract/pact` packages (new consumer test classes, new `@PactVerifyProvider` methods); ADR 0035 and 0036; ARCHITECTURE.md sections 3 and 7 rows, ADR 0019 rows; `docs/decisions/agent-staff.md`, `DONE-staff.md`. |
| **Frontend agent** | `feature/staff-ui` | `frontend/web/**` except the Pact agent's files above; ADR 0037; ARCHITECTURE.md section 6 frontend tree; `docs/decisions/agent-staffui.md`, `DONE-staffui.md`. |

**Order.**
1. The Pact agent commits the seam, the pact-js setup, the clean script, the CI change and one working
   pair (`web` → `progression-service`: standing, ranking, points) first, then writes
   `docs/decisions/READY-pact-web.md`.
2. The staff agent commits the staff controllers and the banking `extend` endpoint early, then writes
   `docs/decisions/READY-staff-api.md` on its branch. The Pact agent merges `feature/staff` into its
   branch once that file exists and writes the `web` pacts and provider states for `/api/staff/**`
   and `/loans/{id}/extend` (frozen tables above) in its own files.
3. The frontend agent builds from `main` against the frozen tables; it does not need either READY file.
4. The integrator merges `feature/pact-web`, then `feature/staff`, then `feature/staff-ui`, and runs
   nothing. Expected conflicts: `ci.yml` (Node version vs image matrix: keep both), ADR 0019 tables,
   README, `frontend/web/package-lock.json` (take the Pact agent's).

Each agent writes `docs/decisions/agent-<name>.md` and `DONE-<name>.md` with a "not verified locally"
list.

## Tests CI must run

- **Pact:** `./gradlew pactConsumerTests` and `npm run test:pact` leave `contracts/pacts` unchanged;
  every `web-<service>.json` verified by that service's `WebHttpPactProviderTest` in `./gradlew build`;
  the B4 pairs exist and are verified.
- **Domain:** jobs per asset kind at the formula's edges (1,499 / 1,500 km; 30 / 31 cabin units); agency
  and idle at `permanent` below, equal to and above `jobs`; payroll; hiring bounds, one pending, cap at
  jobs with refund; retirement bounds; payroll carry-over; the extension (charges rounding, bound by
  the longest term, payment pending, not active); `structuralProfit` with payroll.
- **Application with fakes:** hub, route, aircraft open and close → `WorkforceChanged` with the right
  payroll; a hiring paid, rejected, timed out and answered late; a payroll day paid, rejected and
  carried; operations stores `payroll` on a settled day; an extension publishes `LoanTermsChanged`
  `EXTEND`.
- **Testcontainers:** two payroll jobs pay each player-day once; staff `V1`; operations `V5` on
  existing rows; staff through Kafka from network, fleet and wallet events.
- **ArchUnit:** the three round 5 rule classes in staff-service.
- **Frontend:** schema tests, the hire flow with polling, retire bounds, the extend control and its
  errors, the payroll column, the `staff` category label.
- **e2e (integrator extends):** first player: after the first hub `GET /api/staff` shows `jobs >= 25`
  and only agency workers; hire 10 → `HIRED`, permanent 10, cash down by 3,000 (plus flights); a
  settled day shows `payroll > 0` and `structuralProfit = revenue − costs − loanCharges − payroll`;
  retirement with no idle staff → 409 `staff.not_enough_idle_workers`. Second player: extend the
  MINIBANK loan by 1 week → 200 with `weeksLeft` + 1 and a lower or equal `weeklyPayment`; extending
  past the longest term → 400 `banking.invalid_term`. Compose and CI env: `STAFF_PAYROLL_INTERVAL=PT5S`.

## Round 11 and later (not in round 10)

Round 10 takes only staff and payroll from the remaining feature list because a new service, the
frontend pacts and the extension already fill three builders. The rest is split (to be frozen in the
round 11 brief):

- **Round 11:** services and the Services page (operations owns the settings; research items unlock the
  outer settings; effects as characteristic points; feature 35 and the services half of 16); staff
  **training** and its characteristic bonuses, managers (rest of 15, 36); the **multiple-purchase
  discount** (fleet orders gain a quantity; one point per extra aircraft up to our cap; research raises
  the cap; 38); a **crisis card** on Home when the seven-day average is negative, linking to the tips
  (our design: no mechanic in the source; 29 / 41). Probably still too big for one round: if so,
  training moves to round 12.
- **Round 12:** **financial-markets loans** with a C to AAA rating from the player's forecast of the
  structural profit eight days ahead (page `827` must be re-read first: it failed in round 10) (40);
  the **cash-flow forecast** by column (turnover, flight costs, marketing, loans, purchases and sales,
  miscellaneous) built from the wallet history and the known weekly charges (41); **cargo** (37) as its
  own context if it is still wanted.
- **Not planned:** the **Lab bonus currency** (39) needs a bonus currency we do not have (feature 21,
  premium and bonus currencies are out of scope); revisit with currencies.

## Out of scope

Training, managers and characteristic bonuses from staff; staff research perks; hub-size effects on
jobs; strikes or penalties for unpaid payroll; services; cargo; market loans; forecasts; taxes, rent
and alliance tax in the structural profit; Home changes; a Pact Broker.
