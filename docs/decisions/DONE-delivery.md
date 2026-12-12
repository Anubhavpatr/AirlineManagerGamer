# DONE: delivery delay and selling aircraft (Agent 1, round 6)

Branch `feature/fleet-delivery-sale`. Not pushed. Decisions: [agent-delivery.md](agent-delivery.md).
Design: [ADR 0020](../adr/0020-delivery-delay-and-selling-aircraft.md).

## What was built

**fleet-service**
- Status machine `PENDING_PAYMENT → IN_DELIVERY → IN_SERVICE → SOLD` (cancel paths unchanged).
  `Aircraft`: `deliveryDueAt`, `soldAt`, `confirmPayment(requestId, deliveryTimes, now)` (purchase →
  `IN_DELIVERY` + `AircraftDeliveryScheduled`), `deliver(now)` (publishes `AircraftDelivered`
  unchanged), `saleValue(clock, now)`, `sell(minValue, requestId, clock, now)`. `IN_DELIVERY` blocks
  assignment, cabin change, check and sale through the existing in-service guard (Agent 2's
  `assignTo`/`reassign` untouched).
- `DeliveryTimes` (`app.fleet.delivery.light|medium|heavy`, 10/30/60 min), `SaleRules`
  (factors 0.80…0.40, wear term, 10 % parts floor, own price snapshot), `SaleQuote`.
- `V5__aircraft_delivery_and_sale.sql`: new columns, named checks for the five states, `SALE`
  purpose, partial index `ix_aircraft_delivery_due`, unique `ux_money_request_sale`.
- `findDeliveryDueForUpdateSkipLocked(now, limit)` (native `FOR UPDATE SKIP LOCKED`), `DeliveryService`
  (batches ≤ 25), `DeliveryJob` (lease `fleet.delivery`, `app.fleet.delivery-check-interval` 15 s,
  jittered start, ≤ 40 batches, release in `finally`).
- `GET /api/fleet/aircraft/{id}/sale-quote`, `POST /api/fleet/aircraft/{id}/sale {minValue}` → 202;
  guard under `PESSIMISTIC_WRITE`; `409 fleet.sale_value_changed`; credit via the outbox as
  `wallet.CreditRequested` reason `aircraft.sale`. `SOLD` left out of the fleet list.
- Events `fleet.AircraftDeliveryScheduled` v1, `fleet.AircraftSold` v1 (payload records
  `AircraftDeliveryScheduledPayloadV1`, `AircraftSoldPayloadV1`).

**home-view-service**
- `V7__home_fleet_on_order.sql` (`on_order`, `CHECK >= 0`).
- `HomeFleet`: `aircraftDeliveryScheduled` (+1 on order), `aircraftDelivered` (also −1 on order,
  silent floor at 0), `aircraftSold` (−1 aircraft, −1 unassigned); listener, use case, inbox and
  `lockForProjection` as for the 6a handlers. Dashboard: additive `fleet.onOrder`.

**Docs**: ADR 0020; ARCHITECTURE.md section 7 only (two catalogue rows, `AircraftDelivered`
description, `aircraft.sale` reason, fleet and home-view consumer rows); decision log D1–D12 with the
lock sites and the job table for Agent 2's ADR 0019 inventory.

## Checks run here

`./gradlew :services:fleet-service:build :services:home-view-service:build` (with `--rerun-tasks`):
green. fleet-service 161 tests, home-view-service 132 tests, 0 failed, including `ArchitectureTest`
and the coordination rules.

## Needs CI (written, **not verified locally**: no Docker per the rules)

- `FleetDeliveryAndSaleIntegrationTest` (new): purchase → `IN_DELIVERY` → job → `IN_SERVICE` with the
  three events; two delivery-job instances (4 parallel runs, 30 aircraft) deliver each aircraft exactly
  once; the claim skips a row held by another transaction; sale end to end (quote, stale guard 409,
  202, wallet credit `aircraft.sale`, list without `SOLD`, `AircraftSold` payload); a sale racing an
  assignment, 6 rounds, exactly one winner and a clean 409; V5 on seeded 6a rows (Flyway to 4, seed,
  to 5, rows untouched, new checks and indexes enforced).
- `FleetServiceIntegrationTest` (changed): delivery 1 s, runs the delivery job while waiting for
  `IN_SERVICE`, event counts include `AircraftDeliveryScheduled`; the fake wallet now applies credits.
- `HomeViewFleetIntegrationTest` (changed): `fleet` has three fields; new test for on order,
  delivered and sold counts through Kafka, with redeliveries.

Run with `./gradlew integrationTest`.

## Deviations and things to know

- The `SALE` money request is stored settled (`PAID`) at once: fleet does not consume
  `WalletCredited`, so a pending sale request would be expired by the payment timeout (D6).
- Delivery property names are `app.fleet.delivery.light|medium|heavy` (D3).
- With the brief's factors the 10 % parts floor never binds (lowest value 20 %); kept and tested as a
  guard (D7).
- `GET /api/fleet/aircraft/{id}` still returns a sold aircraft (status `SOLD`); only the list hides
  it (D10).
- `deliveredAt` is the job's real delivery instant, not `deliveryDueAt` (D5).
- Existing fleet unit tests (`AircraftTest`, `Fixtures`, `FleetUseCasesTest`, `ListenersTest`,
  `FleetControllerTest`, `InMemoryFakes`) were adapted to the delivery step; `HomeControllerTest`
  now expects three fleet fields.
- The ADR 0019 inventory rows were not added (Agent 2 owns them); my lock sites are in D2 and in
  ADR 0020.
