# Brief: round 11: services and the Services page; multiple-aircraft orders with a discount; a crisis card on Home

> Status: **brief, not implemented.** Frozen contract for round 11, written by the round 10 integrator
> on 2026-12-14. Three builders plus the integrator. The integrator checks the merged code against this
> file.
>
> Read first: `ARCHITECTURE.md` (sections 3, 5, 6, 7, 10, 12, 13), ADR 0018 and 0019 (outbox,
> coordination), 0026 and 0028 (research, its upstream effects), 0031 (characteristics, spending level),
> 0033 and 0034 (Pact, the frontend as consumer `web`), 0035 and 0036 (staff, payroll), and
> `docs/next/round-10-brief.md` (its rules still hold).

## Frozen numbers (read this table first)

| Item | Value |
|---|---|
| ADR services (operations settings, research services track, characteristic points) | **0038** (`0038-services.md`), services agent |
| ADR multiple-aircraft orders and the purchase discount | **0039** (`0039-multiple-aircraft-orders.md`), fleet agent |
| ADR frontend services page, order quantity, crisis card | **0040** (`0040-frontend-services-orders-crisis.md`), frontend agent |
| migrations | operations `V6__service_settings.sql`; research `V2__services_track_and_fleet_purchasing.sql`; fleet `V8__aircraft_orders.sql`; **no other** (staff, wallet, banking, network, world, player, progression, home-view, auth) |
| new service | **none** (no new port; 8093 stays the next free port) |
| new topics | **none** |
| new events | **none** |
| changed events (additive, still v1) | `research.ResearchCompleted`: `track` gains the value `SERVICES`; effect kinds `SERVICE_UNLOCK` (`ref` = `<SERVICE_ID>:PREMIUM` or `<SERVICE_ID>:BUDGET`, no value) and `PURCHASE_DISCOUNT_CAP_BP` (no ref, `value` = the player's new total cap in basis points) |
| new wallet reasons | **none** (orders use `aircraft.purchase` and `aircraft.refund`) |
| new research kinds | `SERVICE` (track `SERVICES`), `FLEET` (track `GENERAL`, does **not** count toward the level rule, like `BONUS`) |
| pact files | `contracts/pacts/<consumer>-<provider>.json`; frontend consumer `web` (ADR 0034) |
| next free numbers after this round | ADR **0041**, port **8093**, operations `V7`, research `V3`, fleet `V9`, staff `V2` |

---

## Sources (Help Center re-read on 2026-12-14)

Playrion's *Airlines Manager* Help Center (English), `https://help.airlines-manager.com/knowledge-base/<slug>/?lang=en`.
Everything here is in our own words. **No text, numbers, names or visuals are copied.** Where the
source gives a number we use a different number of our own; service names and groups are ours. Every
rule below is marked **(source)** or **(ours)**.

**Pages that failed this time:** none in the end. Pages `886` and `827`, which failed with HTTP 500 in
round 10, **loaded** (HTTP 200) on the first attempt. Four pages (`rd-how-to-save-money-with-aircraft-multiple-purchase`,
`crisis-management`, `how-does-my-accounting-work`, `iata-how-to-manage-my-staff`) failed once with a
connection reset and loaded on the retry.

| Page | Loaded | What we take (our words) |
|---|---|---|
| `886` (banks, express loans) | yes (retry of round 10's failure) | Banks come from general research; each has a rate that moves daily and a maximum for each loan type. An express loan: any amount up to the maximum, a chosen period sets the weekly payment (longer: higher starting rate; shorter: heavier on the structural profit). Partial or full early repayment. Due dates can be **moved in one-week steps without a lower rate**. The page does not say which direction, so round 10's choice (shorten and extend) stands. |
| `827` (financial-markets loans) | yes (retry of round 10's failure) | A second loan type with its own capacity. The player forecasts the structural profit eight days ahead; the forecast is judged against the actual figure; falling short lowers a C to AAA rating, a forecast far too low is not rewarded; the rating moves over several loans, applies to every bank, and better ratings lower the rate. Input for round 12. |
| `841` (adapt my services) | yes | Services are set per airline and give bonuses or penalties to characteristics. Passenger services come in several groups of several services, cargo services in fewer groups; each service has five settings, the middle one neutral, the outer ones specialising the airline; locked settings come from research; the active one is highlighted and its effects are shown on hover; some cargo settings cost passenger demand. No numbers. |
| `903` (services research) | yes | A services research track unlocks settings, in two levels (the second a better version); two researches per service with different specialisations; usually one per service is enough; bonus researches give characteristic points directly. No numbers. |
| `rd-how-does-research-work` | yes | Research is paid in a research currency converted at a daily rate; levels unlock after enough research in the level below; each level ends with a bonus research that needs every other one of the level. |
| `rd-how-to-save-money-with-aircraft-multiple-purchase` | yes (retry) | Buying several aircraft at once gives a discount that grows by a fixed step per extra aircraft until a maximum; research raises the maximum, never the step. The page gives a base maximum, a step and the research totals: **we use our own** (below). |
| `crisis-management` | yes (retry) | Advice, not a mechanic: one coherent strategy, audit routes and keep the profitable ones, borrow, keep expanding, keep aircraft maintained, hire agency workers permanently, use the Lab. Long absence parks aircraft (not modelled). |
| `how-does-my-accounting-work` | yes (retry) | Unchanged from round 10: the structural profit is the day's revenue minus payroll and maintenance minus a seventh of each weekly charge and of the last tax; its 7-day average sets stars and ranking; taxes in brackets, weekly; tax can be spread through general research. |
| `iata-how-to-train-my-staff` | yes | Recruits give no bonus until trained; several training areas, each touching three characteristics; two steps (entry, then professional); a slider picks how many to train; a gauge per area turns into characteristic points; retiring entry-level staff saves wages; idle staff are paid without bonus. Input for round 12. |
| `iata-what-is-the-current-agency-workers-penalty` | yes | A salary grid by staff level (agency, recruit, entry, professional, manager); bonuses are counted per block of employees, higher levels touch more bonus categories; managers each cover a fixed number of employees and make each covered employee cheaper, and cost more when the ratio is exceeded. Input for round 12. |
| `iata-how-to-manage-my-staff`, `iata-how-to-hire-staff`, `iata-what-is-the-workers-distribution` | yes | Unchanged from round 10 (round 10 built hiring and the distribution by asset). |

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
- **Outbox-only publishing** for events and wallet commands. One aggregate per transaction.
- **Frontend:** zod for every response (`z.infer`, additive fields `.optional()`), React Query with
  `<feature>Keys`, polling only through `usePollUntilSettled`, rules in plain tested functions, tests on
  `shared/testing/render.tsx`.
- **New contracts have pacts, including the frontend web pact** (round 9 P-e, round 10 P10-a/b): every
  new or changed event, service-to-service call and frontend-to-backend endpoint ships in the same round
  with its consumer pact and its provider verification. The frontend pact tests call the **real** api
  functions (no local request helpers); the provider states are the frozen strings below. A consumer
  test states only what it reads; one interaction per variant and per nullable field the consumer reads;
  fixed examples only. `npm run test:pact` and `./gradlew pactConsumerTests` must leave
  `contracts/pacts` unchanged.
- New migrations use the frozen numbers; never edit an applied one. Every changed event goes into
  ARCHITECTURE.md section 7 (catalogue, consumers, versioning note).

---

# Part 1. Services (services agent, ADR 0038)

## S-a. Catalogue (ours: names, groups and numbers)

The source has passenger and cargo services in groups, five settings each, the middle one neutral
(**source**). We model **passenger services only** (cargo is round 13), **three groups of four**
(**ours**), settings **−2, −1, 0, +1, +2** (**source**: five settings, middle neutral; the values and
their meaning are ours). Negative settings are the budget side, positive the premium side (**ours**).
Settings ±1 are open to everyone; **±2 are locked** until the matching research is done (**source**:
locked settings come from research; which ones are locked is ours).

Each service has a **main characteristic** `M` and a **counterweight** `W` (**ours**). Per step `s`:
`points[M] += s × mainPerStep`, `points[W] −= s × counterPerStep`, and the day's **cost per passenger**
changes by `s × costPerStep` CASH (negative = saving).

| serviceId | group | label (ours) | M | mainPerStep | W | counterPerStep | costPerStep |
|---|---|---|---|---|---|---|---|
| `DESKS` | `GROUND` | Desks and queues | `RELIABILITY` | 12 | `VALUE_FOR_MONEY` | 6 | 1 |
| `LOUNGES` | `GROUND` | Lounges | `COMFORT` | 14 | `VALUE_FOR_MONEY` | 7 | 2 |
| `BAGGAGE` | `GROUND` | Baggage handling | `RELIABILITY` | 10 | `VALUE_FOR_MONEY` | 5 | 1 |
| `GATES` | `GROUND` | Gate service | `ONBOARD_EXPERIENCE` | 8 | `VALUE_FOR_MONEY` | 4 | 1 |
| `SEAT_PITCH` | `CABIN` | Seat pitch | `COMFORT` | 16 | `VALUE_FOR_MONEY` | 8 | 2 |
| `CATERING` | `CABIN` | Catering | `ONBOARD_EXPERIENCE` | 14 | `VALUE_FOR_MONEY` | 7 | 2 |
| `ENTERTAINMENT` | `CABIN` | In-flight entertainment | `ONBOARD_EXPERIENCE` | 12 | `VALUE_FOR_MONEY` | 6 | 1 |
| `CREW_RATIO` | `CABIN` | Cabin crew ratio | `SAFETY` | 10 | `VALUE_FOR_MONEY` | 5 | 2 |
| `STOPOVERS` | `PARTNERS` | Stopover stays | `EXTRAS` | 14 | `VALUE_FOR_MONEY` | 6 | 1 |
| `RAIL_LINKS` | `PARTNERS` | Rail and coach links | `EXTRAS` | 10 | `VALUE_FOR_MONEY` | 4 | 1 |
| `CLUB` | `PARTNERS` | Frequent-flyer club | `EXTRAS` | 12 | `VALUE_FOR_MONEY` | 5 | 1 |
| `SAFETY_AUDITS` | `PARTNERS` | Safety audits | `SAFETY` | 14 | `VALUE_FOR_MONEY` | 5 | 1 |

The catalogue is a Java constant in operations' domain (`ServiceCatalogue`), not a table.

## S-b. Effects in operations (characteristic points, cost)

- `S[c]` = Σ over the twelve services of the signed points above for the game day's settings.
- `CharacteristicsRule`: every value becomes `formula + A[c] + S[c]`, still rounded half up and
  clamped to 0..1000. `SAFETY = 500 + S[SAFETY]` (was fixed at 500; round 9's "SAFETY not
  allocatable" stays: `A[SAFETY]` is always 0). With no flight that day: `500 + A[c] + S[c]`.
- Cost: `servicesCostPerPassenger` = Σ `setting × costPerStep` (may be negative). Each route line's
  costs gain `passengers × servicesCostPerPassenger`, and a line's costs never go below 0 (floor). The
  bonuses (round 9 `effects`) are computed from the new values unchanged.
- Settings apply **from the next game day** and a service can be changed **once per game day of
  cooldown** (`P1D` game time), exactly like round 9's spending level (`SpendingChange`: a history row
  per change with `effectiveFrom`; the settlement of day `D` reads the newest row with
  `effectiveFrom <= D`). A player with no row has every setting at 0. Changing is free (**ours**).

## S-c. Unlocks (research → operations)

- Research `V2`: track **`SERVICES`** (new value of `track`; CHECK constraint widened in V2), kind
  **`SERVICE`**. Per service two items: `SRV-<SERVICE_ID>-PREMIUM` (unlocks +2) and
  `SRV-<SERVICE_ID>-BUDGET` (unlocks −2) (**source**: two researches per service with different
  specialisations). Level 1 of the services track: the `GROUND` and `CABIN` items, requirement general
  level 1 with 2 items done (`general_level` 1, `general_count` 2); level 2: the `PARTNERS` items,
  general level 2 with 2 items done. Costs (**ours**, in R$ like every research): level 1 `400,000` R$, 600 s; level 2
  `1,200,000` R$, 1,800 s. Effect `SERVICE_UNLOCK`, `ref` = `<SERVICE_ID>:PREMIUM` or
  `<SERVICE_ID>:BUDGET`, no value. The services track has no bonus item in round 11.
- Operations replicates `SERVICE_UNLOCK` into `service_unlock(player_id, service_id, side, research_id,
  completed_at)` PK `(player_id, service_id, side)`, insert `ON CONFLICT DO NOTHING` (unlocks are never
  taken back). Unknown service ids and effect kinds are ignored (logged).
- No consumer switches on `track` today (banking carries it as a plain string, the others ignore it;
  checked by the round 10 integrator). Every consumer ignores unknown effect kinds already (ADR 0028).
  A consumer that later reads `track` must accept unknown values.

## S-d. HTTP API (operations, player from the JWT)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/operations/services` | `{ gameDay, services: [ { serviceId, group, setting, nextSetting \| null, effectiveFrom \| null, changeableAt \| null, budgetUnlocked, premiumUnlocked } ], points: { VALUE_FOR_MONEY, COMFORT, RELIABILITY, ONBOARD_EXPERIENCE, EXTRAS, SAFETY }, costPerPassenger }`; `services` always lists all twelve in catalogue order; `setting` = today's, `nextSetting` = the one from `effectiveFrom` (null when none pending); `points` and `costPerPassenger` are for **today's** settings; `gameDay` null before the world clock starts |
| `GET` | `/api/operations/services/catalogue` | `[ { serviceId, group, mainCharacteristic, mainPerStep, counterCharacteristic, counterPerStep, costPerStep } ]` (static; no JWT player data, JWT still required) |
| `PUT` | `/api/operations/services/{serviceId}` `{ setting }` | `200` with the `GET /api/operations/services` body; errors `operations.unknown_service` 404, `operations.invalid_setting` 400 (not an integer in −2..2), `operations.setting_locked` 409 (±2 without the unlock), `operations.service_change_cooldown` 409 (the ProblemDetail carries `changeableAt`, like the spending cooldown) |

`GET /api/operations/characteristics` gains per characteristic an additive `services` (points from
services, integer); the frontend reads it `.optional()`.

## S-e. Pacts of this part (services agent)

| Consumer ← provider | Interactions (descriptions frozen) |
|---|---|
| operations ← research | `research.ResearchCompleted v1: service unlock` (the existing lowercase style, like `…: aircraft unlock`) |
| fleet ← research | provider side only: research verifies `research.ResearchCompleted v1: purchase discount cap` (consumer test by the fleet agent) |
| web ← operations | provider states in operations' `WebHttpPactProviderTest`: `"player <uuid> is logged in and has default services"`, `"… and has services with a pending change"`, `"… and has the LOUNGES premium setting unlocked"`, `"… and changed LOUNGES today"` (the frontend agent writes the interactions) |

---

# Part 2. Multiple-aircraft orders (fleet agent, ADR 0039)

## F-a. Discount (source: grows by a step per extra aircraft up to a cap research raises; numbers ours)

- `discountBp(n, capBp) = min(capBp, 150 × (n − 1))` basis points for an order of `n` aircraft of one
  model. Base cap **600** bp (**ours**). Research totals (`PURCHASE_DISCOUNT_CAP_BP`): `GEN-FLEET-1`
  800, `GEN-FLEET-2` 1,000, `GEN-FLEET-3` 1,200 (**ours**), the player's cap = the largest total of
  their done items, else 600.
- `unitPrice = model.price − floor(model.price × discountBp / 10,000)`; `total = n × unitPrice`.
- `1 <= n <= 10` per order (**ours**). One model and one cabin layout per order.
- Research `V2` (services agent's migration, values above): kind `FLEET`, track `GENERAL`, items
  `GEN-FLEET-1` level 2, `GEN-FLEET-2` level 3, `GEN-FLEET-3` level 4, costs 800,000 / 2,400,000 /
  6,000,000 R$, durations 900 / 2,700 / 7,200 s, each requiring the previous one; `FLEET` does not
  count toward the level rule and does not block the level's bonus.
- Fleet replicates the cap into `purchase_discount_cap(player_id PK, cap_bp, completed_at)` (largest
  value wins; insert `ON CONFLICT DO NOTHING`, then `PESSIMISTIC_WRITE`).

## F-b. The order (aggregate `AircraftOrder`, fleet `V8`)

- `aircraft_order(order_id PK, player_id, model_id, economy, business, first, quantity, unit_price,
  discount_bp, total, request_id UNIQUE, status, created, requested_at, resolved_at, refund_request_id)`;
  status `PAYMENT_PENDING → PAID → COMPLETED`, or `REJECTED`, or `TIMED_OUT`.
- `POST` → one `wallet.DebitRequested` `aircraft.purchase` for `total` (request id = the order's). On
  `WalletDebited` → `PAID`; `WalletDebitRejected` → `REJECTED`; no answer within the existing fleet
  payment timeout → `TIMED_OUT`, a late debit refunded with `aircraft.refund` (as single aircraft).
- Job **`fleet.order-fulfilment`** (lease, 15 s, `app.fleet.order-fulfilment-interval`): claims `PAID`
  orders `FOR UPDATE SKIP LOCKED LIMIT 25`; per order and aircraft **one mini transaction**: lock the
  order (`SKIP LOCKED`), domain re-check `created < quantity`, insert one `Aircraft` with id v5
  `order:<orderId>:<n>` (PK backstop) **already paid**, starting `IN_DELIVERY` with the existing
  delivery rule, recording `AircraftOrdered` (price = `unitPrice`, `purchaseRequestId` = the order's
  request id) then `AircraftDeliveryScheduled`; `created += 1`; `COMPLETED` at `quantity`. At most 40
  aircraft per run. Lock order: the order row, then the new aircraft row.
- The order timeout joins the existing `fleet.payment-timeout` job as a second claim (orders, after
  the aircraft claim), same rules: `FOR UPDATE SKIP LOCKED` (<= 25), domain re-check, at most 40
  batches per run. `POST /api/fleet/aircraft` (one aircraft, no discount) is unchanged.
- Consumers of `AircraftOrdered`/`AircraftDeliveryScheduled`/`AircraftDelivered` (home-view, staff,
  operations) see the usual per-aircraft sequence; no event changes.

## F-c. HTTP API (fleet, player from the JWT)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/fleet/orders/quote?modelId=&quantity=` | `{ modelId, quantity, listPrice, discountBp, unitPrice, total, capBp }`; `fleet.invalid_quantity` 400, `fleet.model_not_found` 404, `fleet.model_locked` 409 |
| `POST` | `/api/fleet/orders` `{ modelId, economy, business, first, quantity }` | `202 { orderId, modelId, quantity, unitPrice, discountBp, total, status: "PAYMENT_PENDING", created: 0, aircraftIds: [] }`; `fleet.invalid_quantity` 400, `fleet.invalid_cabin` 400, `fleet.model_not_found` 404, `fleet.model_locked` 409 |
| `GET` | `/api/fleet/orders/{orderId}` | the same body with `status` `PAYMENT_PENDING \| PAID \| COMPLETED \| REJECTED \| TIMED_OUT`, `created` and `aircraftIds` so far; `fleet.order_not_found` 404 |

## F-d. Pacts of this part (fleet agent)

| Consumer ← provider | Interactions (descriptions frozen) |
|---|---|
| fleet ← research | `research.ResearchCompleted v1: purchase discount cap` (consumer test here, in the existing `ResearchEventsPactTest`; provider method by the services agent) |
| wallet ← fleet | no new description: orders send `wallet.DebitRequested v1: aircraft.purchase in CASH` and `wallet.CreditRequested v1: aircraft.refund in CASH`, already verified; the fleet agent checks the existing provider methods still produce them |
| web ← fleet | provider states in fleet's `WebHttpPactProviderTest`: the existing `"player <uuid> is logged in and sees the catalogue"` (quote, order accepted, an unknown order id), `"… and sees a model locked by research"` (`fleet.model_locked`) and `"… and cannot order some aircraft"` (`fleet.invalid_quantity`, `fleet.invalid_cabin`); new `"… and has an order being paid"` and `"… and has a completed order"` |

---

# Part 3. Frontend (frontend agent, ADR 0040)

- **`/services`** (`features/services`, dock link "Services", `paths.services`, route in `App.tsx`):
  three groups, each service with a five-step control (−2..+2), ±2 shown locked with a link to the
  research page when not unlocked, today's and the pending setting with `effectiveFrom`, the cooldown
  (`changeableAt`) disabling the control, the totals (`points`, `costPerPassenger`) and, per setting, a
  preview of its effect computed from the catalogue by a plain tested function. Keys `servicesKeys`; a
  change invalidates services, characteristics and Home.
- **Characteristics panel:** shows the `services` part when present.
- **Fleet purchase:** a quantity control (1..10) on the buy form with the quote (`discountBp` as a
  percentage with one decimal, unit price, total, cap); quantity 1 keeps the old endpoint; quantity > 1
  posts an order and polls `GET /api/fleet/orders/{id}` with `usePollUntilSettled` until `COMPLETED`,
  `REJECTED` or `TIMED_OUT` (the `PAID` state keeps polling); invalidates fleet and Home.
- **Crisis card on Home** (**ours**; the source only has advice): shown when `standing.sevenDayAverage <
  0` (an existing field): a short card in our words with three to five tips that link to our pages
  (routes and audits, bank, staff hiring, research/Lab, services), dismissible for the session
  (`sessionStorage`), tested as a plain function `shouldShowCrisisCard(home)`. No backend change.
- **Web pacts (this agent, ADR 0034 layout):** new `features/services/api/servicesApi.pact.test.ts`;
  new interactions in `fleetApi.pact.test.ts` (quote, order, order status per status value, the mapped
  errors) and `homeApi.pact.test.ts` (a negative `sevenDayAverage` if not already pinned), all calling
  the real api functions with the provider states frozen above; `npm run test:pact` regenerates the
  `web-*.json` files, committed.

---

## Ownership (disjoint)

| Agent | Branch | Owns |
|---|---|---|
| **Services agent** | `feature/services` | `services/operations-service/**` (main and tests, including its `WebHttpPactProviderTest` states and message pact tests), `services/research-service/**` (`V2`, the new kinds, effects and items, the provider methods for both new descriptions); ADR 0038; ARCHITECTURE.md section 3 and section 7 rows for `ResearchCompleted`; ADR 0019 rows; `docs/decisions/agent-services.md`, `READY-research.md`, `DONE-services.md`. |
| **Fleet agent** | `feature/fleet-orders` | `services/fleet-service/**` (V8, orders, cap replica, the job, the timeout, its pact tests and `WebHttpPactProviderTest` states); the fleet-service `environment` line
`APP_FLEET_ORDERFULFILMENTINTERVAL: ${FLEET_ORDER_FULFILMENT_INTERVAL:-PT15S}` in `docker-compose.yml`
(the integrator adds the CI e2e value); ADR 0039; ADR 0019 rows for its job and locks; `docs/decisions/agent-fleetorders.md`, `DONE-fleetorders.md`. |
| **Frontend agent** | `feature/services-ui` | `frontend/web/**` (including the `*.pact.test.ts` files above and the regenerated `contracts/pacts/web-*.json`), ADR 0040, ARCHITECTURE.md section 6 frontend tree; `docs/decisions/agent-servicesui.md`, `DONE-servicesui.md`. |

**Order.**
1. The services agent commits research `V2` (all items including `GEN-FLEET-*`), the two effect kinds and
   the two provider methods first, then writes `docs/decisions/READY-research.md`. The fleet agent merges
   `feature/services` once that file exists (for the provider side of its consumer pact).
2. The services agent commits the operations endpoints early and writes `READY-services-api.md`; the
   fleet agent writes `READY-orders-api.md` after its endpoints. The frontend agent builds against the
   frozen tables from `main` and merges both branches when the READY files exist, to run
   `npm run test:pact` and commit the `web-*.json` files.
3. The integrator merges `feature/services`, then `feature/fleet-orders`, then `feature/services-ui`,
   and runs nothing. Expected conflicts: ADR 0019 tables, ARCHITECTURE.md section 7, `contracts/pacts`
   (take the frontend agent's `web-*.json`, the backend agents' message pacts).

Each agent writes `docs/decisions/agent-<name>.md` and `DONE-<name>.md` with a "not verified locally"
list.

## Tests CI must run

- **Pact:** `./gradlew pactConsumerTests` and `npm run test:pact` leave `contracts/pacts` unchanged;
  the two new message interactions and every new web interaction verified in `./gradlew build`.
- **Domain:** every service at −2, 0 and +2 (points and cost); clamping at 0 and 1000 with services;
  `SAFETY` with services; a line's cost floor at 0; the cooldown and next-day rule; locked ±2;
  `discountBp` at n = 1, 2, the cap edge and above it, with each cap; unit price rounding; quantity
  bounds; the order states; one aircraft per fulfilment step and `COMPLETED` at `quantity`.
- **Application with fakes:** a setting change and its settlement the next day; `SERVICE_UNLOCK`
  replicated once; an order paid, rejected, timed out, answered late (refund); fulfilment resumed after
  a crash between two aircraft (no duplicate: v5 id); the cap replicated (largest wins).
- **Testcontainers:** operations `V6` on existing rows; research `V2` on an existing catalogue (items
  added, existing progress untouched); fleet `V8`; two fulfilment jobs create each aircraft once.
- **ArchUnit:** the three rule classes stay green in operations, research and fleet.
- **Frontend:** schema tests, the services control (locked, cooldown, pending), the preview function,
  the order flow with polling, the quantity bounds and quote, the crisis card shown/hidden/dismissed.
- **e2e (integrator extends):** first player: `GET /api/operations/services` lists twelve services at 0;
  `PUT LOUNGES +1` → 200 with `nextSetting` 1; a second change the same game day → 409
  `operations.service_change_cooldown`; `PUT LOUNGES +2` → 409 `operations.setting_locked`. Second
  player: a quote for 3 aircraft shows `discountBp` 300; an order of 3 → `COMPLETED` with three
  `aircraftIds` and cash down by `total` (plus the staff category, which moves every game day since the
  player's round 9 hub: the round 10 smoke's `cash_matches_with_flights` pattern); quantity 11 → 400
  `fleet.invalid_quantity`. Compose and CI env: `FLEET_ORDER_FULFILMENT_INTERVAL=PT5S`.

## Round 12 and later (not in round 11)

Round 11 takes services, the multiple-purchase discount and the crisis card. **Staff training and
managers move to round 12** (decision of the round 10 integrator): they need staff levels, a training
saga and a new staff → operations bonus event, which would make a fourth builder; services already
change `CharacteristicsRule`, and two agents changing it in one round would collide.

- **Round 12:** staff **training** (levels entry and professional, training areas each touching three
  characteristics, a gauge per area turning into points: source; numbers ours) and **managers** (one per
  block of employees, a saving per covered employee: source; numbers ours), published by staff as a new
  event to operations (rows 15, 36); **financial-markets loans** with a C to AAA rating from the
  player's forecast of the structural profit eight days ahead (page `827`, read in round 11) (40); the
  **cash-flow forecast** by column (41).
- **Round 13:** **cargo** (37) as its own context, including cargo services (S-a leaves them out).
- **Not planned:** the Lab bonus currency (39), as in round 10.

## Out of scope

Cargo and cargo services; a second, better version of each service research (the source's two levels
per research; our tree levels 1 and 2 in S-c are something else) and the services bonus item;
staff training, managers and staff research perks; market loans; forecasts; taxes, rent and alliance
tax; a Pact Broker; a new service.
