# Brief: round 6 (phase 6b): delivery delay, selling aircraft, weekly calendar

> Status: **brief, not implemented.** This is the frozen contract for round 6, and Agent 4 checks
> the merged code against it. Read `ARCHITECTURE.md` (sections 3, 5, 6, 7, 13) first, then
> ADR 0011 (fleet), ADR 0012 (Home fleet), ADR 0018 (outbox relay), ADR 0019 (database
> coordination) and `docs/next/feature-inventory.md` (features 6, 8, 14).
> ADR numbers: **0020** (Agent 1), **0021** (Agent 2), **0022** (Agent 3). 0017 stays reserved for
> the operations context (phase 7).

## Why

Phase 6a delivers an aircraft the moment it is paid for, has no way to get rid of one, and stores
only a weekly rotation count. Phase 6b makes a fleet something the player plans:

- an order arrives after a delay;
- an aircraft that is no longer wanted can be sold for a value that falls with age and wear;
- each aircraft has a weekly calendar of departures, with a visible utilisation figure.

Phase 7 (operations and revenue) reads the supply from Fleet, so the calendar comes first.

## Sources

These pages were read for this brief on 2026-12-12 (Playrion's *Airlines Manager* Help Center,
English). Each one loaded on the first try. Everything below is in our own words. We copy no text,
numbers, names or visuals from them, and every number in this brief is our own.

| Page | What we took from it (our words) |
|---|---|
| `knowledge-base/purchaselease-of-an-aircraft` | A bought aircraft has to travel to the player's hub before it can fly, and that takes a while. The page gives no duration. The wait can be skipped by paying premium currency, and a subscription shortens it. The round-trip time is twice the sum of the flight time and one hour of boarding. |
| `knowledge-base/your-aircraft` | An aircraft shows its purchase date and price, its age, a condition percentage and a "use" percentage (low use means there is room for more flights). The page has no rule for selling. |
| `knowledge-base/schedule` | Flights go into a weekly schedule. The advice is to keep use above 90 %, and to pick flight lengths that divide a day evenly so the aircraft has no gaps. A gap means the aircraft sits on the ground and earns nothing. The page gives no slot size, no departure-time rule and no rule about overnight flights. |
| `knowledge-base/4871` (typical week) | Per route there is a chart of seats offered against demand, coloured by status, with the aircraft that serve the route and their days. This needs demand, so it belongs to phase 7. |
| `knowledge-base/second-hand-market` | Players sell aircraft to each other by auction. The seller sets an opening price between a "sell for parts" value and the list price, plus an instant-buy price. An auction lasts at least a couple of hours and cannot be cancelled. There are limits per day and per week, and a fee on a successful sale that grows with the price relative to list. The page does not define the "sell for parts" value. It was written while the feature was still being built. |
| `feature-inventory.md` #26 (Tycoon mode page) | In the fast mode game time runs faster, but real-time things such as delivery stay in real time. |

In this brief, each rule is marked **(source)** when it comes from the notes above and **(ours)**
when it is our design.

## Rules that every new piece of code follows (acceptance criteria)

These are the round 5 rules from `docs/next/multi-instance-hardening-brief.md`, ADR 0018 and
ADR 0019. Agent 4 checks each one.

- **R1.** Coordination lives in the database only. Load an existing aircraft with
  `PESSIMISTIC_WRITE`. Claim work rows with `FOR UPDATE SKIP LOCKED`. Use an advisory xact lock for
  a first insert. Never use `synchronized`, Java locks, in-memory shared state or `@Version`.
- **R2.** No network call inside a transaction. This round adds no new remote port. If one turns
  out to be needed, it gets `@RemoteCall` and the runtime guard, and is called before the
  transaction.
- **R3.** Every retry is bounded and spread out. New events go through the outbox only
  (`DomainEventPublisher`), which gives retry, backoff and `DEAD` for free. New Kafka listeners use
  the existing error handler (5 attempts, then the DLT).
- **R4.** Each mini transaction does one thing. A class that takes more than one lock documents its
  lock order in its Javadoc. Every new lock site gets a row in the ADR 0019 lock inventory.
- **Jobs.** Every new scheduled job takes a `JobLeases` lease and claims rows with
  `FOR UPDATE SKIP LOCKED` in batches of at most 25. The domain re-checks each claimed row, and the
  lease is released in `finally`. The job is registered with `JobSchedules.jitteredInitialDelay`.
  No bare `@Scheduled`.
- **Frontend.** Every response is parsed with a `zod` schema in the api module, with types from
  `z.infer`. All server state goes through React Query: invalidation after mutations, and polling
  only through `refetchInterval` with a stop condition (`usePollUntilSettled`). Tests use
  `shared/testing/render.tsx`.
- **Schema and events.** Add new Flyway migrations with the version numbers below and never edit an
  applied one. List each new event in ARCHITECTURE.md (context table, topics, catalogue) with its
  payload record. Follow the versioning rules in section 7.

## Migrations (frozen numbers)

| Service | Migration | Owner |
|---|---|---|
| fleet | `V5__aircraft_delivery_and_sale.sql` | Agent 1 |
| fleet | `V6__scheduled_departure.sql` | Agent 2 |
| home-view | `V7__home_fleet_on_order.sql` | Agent 1 |

## A. Delivery delay (Agent 1, ADR 0020)

- **(source)** A paid aircraft is not available at once. It has to travel to the player, and the
  delay runs in **real time** even in the fast mode.
- **(source, deferred)** Skipping the wait with premium currency is **out of scope** for this round.
  It needs a debit in a currency other than cash; take it up with the shop and currencies work.
- **(ours)** New state `IN_DELIVERY` between payment and service:

  ```
  PENDING_PAYMENT ──purchase paid──► IN_DELIVERY ──delivery due──► IN_SERVICE ──sold──► SOLD
  ```

  Aircraft that are already `IN_SERVICE` stay as they are. `cancel`, refund and payment timeout
  are unchanged.
- **(ours)** The delivery time depends on the model's category and can be configured under
  `app.fleet.delivery.*`. Defaults: category 1 to 4 **10 minutes**, 5 to 7 **30 minutes**, 8 to 10
  **60 minutes**. Tests set a few seconds. When the purchase debit is confirmed, store
  `deliveryDueAt = paidAt + duration`.
- **(ours)** While an aircraft is `IN_DELIVERY` it cannot be assigned, have its cabin changed,
  get a check or be sold (`fleet.aircraft_not_in_service`). Its wear and age clock starts at the
  real delivery instant, as today.
- **(ours) Delivery job** `fleet.delivery`, `app.fleet.delivery-check-interval` (default 15 s). It
  takes the lease, then in each mini transaction calls
  `findDeliveryDueForUpdateSkipLocked(now, 25)`, then `deliver(now)` (the domain re-checks the
  state and the due time), then `save` and publish. It releases the lease in `finally`.
- **Events.** The existing `fleet.AircraftDelivered` v1 now fires at the real delivery, with an
  unchanged payload, so Home and every consumer keep working. New event
  `fleet.AircraftDeliveryScheduled` v1 `{ aircraftId, playerId, modelId, registration,
  deliveryDueAt }` fires when the purchase is paid.
- **Home** (`V7`): `home_fleet.on_order` counts `+1` on `AircraftDeliveryScheduled` and `-1` on
  `AircraftDelivered`, never below 0. It uses the inbox, as the other handlers do. The dashboard
  response gets the additive field `fleet.onOrder`.
- **API.** `Aircraft` responses get `deliveryDueAt` (null once delivered) and the status
  `IN_DELIVERY`.

## B. Selling an aircraft (Agent 1, ADR 0020)

- **(source)** In the reference game, players sell to each other by auction (with a reserve price,
  an instant-buy price, a minimum duration and a fee), or "for parts". **(ours) This round has
  only an instant sale to the market.** A player-to-player auction is a later round. It would
  need an auction aggregate, a lease job to close auctions and anti-abuse limits.
- **(ours) Sale value.** `value = floor(purchasePrice × ageFactor(ageBand) × (1 − wear% / 200))`,
  and never less than the **parts value** `floor(purchasePrice × 0.10)`. The age factors per band
  1 to 5 are `0.80, 0.70, 0.60, 0.50, 0.40`. Use the price from the aircraft's own snapshot, not
  the current catalogue.
- **(ours) Rules.** Only an aircraft that is `IN_SERVICE`, unassigned and has no pending money
  request can be sold (`fleet.aircraft_assigned`, `fleet.payment_pending`,
  `fleet.aircraft_not_in_service`).
- **(ours) Price guard (compare-and-set).**
  - `GET /api/fleet/aircraft/{id}/sale-quote` returns `{ value, partsValue, ageBand, wear }`.
  - `POST /api/fleet/aircraft/{id}/sale { minValue }` recomputes the value under the row lock and
    refuses with `fleet.sale_value_changed` (409) when it is below `minValue`. Otherwise it returns
    `202 { aircraftId, value, requestId }`.
- **(ours) Flow.** The sale is one transaction on one aggregate. The aircraft becomes `SOLD`
  (terminal) and records a `MoneyRequest` with purpose `SALE`, a credit. It publishes
  `fleet.AircraftSold` v1 `{ aircraftId, playerId, modelId, registration, value, requestId }`, and
  through the outbox `wallet.CreditRequested` with reason `aircraft.sale`, which is the same path
  refunds use today (ADR 0011). The credit cannot be rejected. A failure there is a wallet or DLT
  problem, never an undo of the sale.
- **Home.** On `fleet.AircraftSold`: `aircraft -1`, and `unassigned -1`, because only an
  unassigned aircraft can be sold.
- **Lists.** `GET /api/fleet/aircraft` leaves out `SOLD` aircraft. The row stays for history.

## C. Weekly calendar (Agent 2, ADR 0021)

- **(source)** Each aircraft has a weekly calendar. The advice is to keep use above 90 %; gaps
  mean the aircraft is idle and earns nothing. A round trip is twice the flight time plus one hour
  of boarding, which is our 6a `roundTripMinutes`, unchanged.
- **(source, phase 7)** The typical-week chart of offer against demand needs demand, so it is
  phase 7. The source sets no slot size, no departure rule and no overnight rule, so the rest is
  ours.
- **(ours) Model.**
  - The week has **10,080 game minutes**, starting Monday 00:00.
  - An aircraft that is assigned to one route (still one route per aircraft) has a set of
    **departures**. Each departure is a minute of the week (`0..10079`) and starts a block of
    `roundTripMinutes`.
  - Blocks must not overlap. A block may wrap from Sunday into Monday (the overlap check is
    modulo 10,080) (`fleet.schedule_overlap`).
  - There is at least one departure (`fleet.invalid_schedule`).
  - `weeklyRotations` becomes **derived**: it is the number of departures. So the 6a weekly
    budget, wear, `maxWeeklyRotations` and every consumer stay correct.
- **(ours) Utilisation** = `weeklyRotations × roundTripMinutes / 10,080`, shown as a percentage. The
  UI marks it green at 90 % or more (the source's advice) and amber below. The API returns it.
- **Storage** (`V6`): a child table `scheduled_departure (aircraft_id, minute_of_week)` with
  primary key `(aircraft_id, minute_of_week)`, saved with the aggregate under the aircraft's
  `PESSIMISTIC_WRITE` lock. The same migration back-fills every assigned aircraft: `N` departures
  placed back to back from minute 0 at `i × roundTripMinutes`. That always fits, because 6a
  enforced `N × roundTrip <= 10,080`. Compute `roundTripMinutes` in SQL exactly as the domain
  does, and cover it with a migration test.
- **API.**
  - `PUT /api/fleet/aircraft/{id}/schedule { routeId, departures: [minuteOfWeek] }` replaces the
    whole week in one transaction. It runs the same fit checks as assignment.
  - The existing `PUT …/assignment { routeId, weeklyRotations }` stays and places the rotations back
    to back from minute 0, so older clients keep working.
  - `GET /api/fleet/aircraft/{id}` returns `departures`, `roundTripMinutes` and `utilisation`.
- **Events.** `fleet.AircraftAssigned` v1 keeps its fields, and `weeklyRotations` is the number of
  departures. Add `departures` only if section 7 allows an additive optional field in v1;
  otherwise there is no event change. A schedule change on the same route publishes
  `AircraftAssigned` again, as a rotation change does today.
- **Wear** keeps the 6a formula. Times within the week do not change flown hours per week.

## D. Frontend (Agent 3, ADR 0022)

- **Fleet page.**
  - `IN_DELIVERY` aircraft show a countdown to `deliveryDueAt`. They are polled with
    `usePollUntilSettled` until `IN_SERVICE`, and Home is invalidated once that happens.
  - A **Sell** action opens a dialog with the quote (value, parts value, age band, wear), then a
    mutation with `minValue = quote.value`. On `fleet.sale_value_changed` the dialog re-quotes and
    asks again.
- **Calendar.**
  - Per aircraft: 7 day columns × 24 hours. Departures snap to 15 minutes in the UI (the API
    accepts any minute).
  - Each block is the round trip. The user clicks to add a departure, clicks a block to remove it,
    and can use "fill the week" to place blocks back to back.
  - The calendar shows utilisation with the 90 % marker, and saves through the schedule mutation.
  - Overlaps are checked on the client for feedback, and the server stays the authority.
- **Home.** Show `fleet.onOrder` in the fleet widget.
- **Rules.** Use the frontend rule above: zod schemas for every new response, React Query keys
  under `fleetKeys`. No new hand-made fetch or poll code. Keep the existing look; the calendar is
  the only new screen element.

## Ownership and files

| Agent | Branch | Owns |
|---|---|---|
| 1 | `feature/fleet-delivery-sale` | fleet `V5`, the delivery job, sale use cases, `AircraftDeliveryScheduled` / `AircraftSold`; home-view `V7` and its handlers; ADR 0020; ARCHITECTURE section 7 (event rows) |
| 2 | `feature/fleet-calendar` | fleet `V6`, `WeeklySchedule` value object (own file), schedule use case and API; ADR 0021; the ADR 0019 inventory rows for both fleet agents' new locks |
| 3 | `feature/fleet-calendar-ui` | `frontend/web` only; ADR 0022; ARCHITECTURE section 6 |

Agents 1 and 2 both touch `Aircraft`. To keep merges small:

- Agent 1 changes the status machine and adds `deliver`, `sell` and `saleValue`.
- Agent 2 changes only `assignTo` / `reassign` and adds `reschedule`, delegating to
  `WeeklySchedule`.
- Neither reformats the other's code.

Each writes a `docs/decisions/DONE-<name>.md` with "not verified locally".

## Tests that CI must run

- Domain unit tests:
  - the state machine with `IN_DELIVERY` and `SOLD`;
  - sale value at each age band and the parts-value floor;
  - schedule overlap, including wrap-around;
  - the derived `weeklyRotations`.
- Application tests with in-memory fakes:
  - deliver, sell, the price guard and reschedule;
  - the events each of them publishes.
- Testcontainers:
  - two delivery-job instances deliver each aircraft exactly once;
  - a concurrent sale and assignment, where exactly one wins and the other gets a clean 409;
  - the `V6` back-fill on seeded 6a data;
  - Home `on_order` and the sold counts through Kafka.
- ArchUnit: the round 5 rule classes stay green (no new `@Transactional` class depends on a remote
  type).
- Frontend: the schema tests with a valid and an invalid sample, the countdown poll stopping, the
  sell flow including the re-quote, and the calendar's add, remove and fill.
- e2e smoke, extended: buy a KS-40, see it `IN_DELIVERY`, wait (test delivery time), assign by
  schedule, unassign, sell, and see the cash go up by the value.

## Out of scope

Leasing (source: weekly payment, fixed seats), skipping delivery with premium currency, the
player-to-player auction market, more than one route per aircraft in one week, the typical-week
offer/demand chart (phase 7), revenue from flights (phase 7).
