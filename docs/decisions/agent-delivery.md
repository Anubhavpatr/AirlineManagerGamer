# Agent 1 (delivery delay and selling) decision log, round 6

Contract: `docs/next/round-6-brief.md` (frozen), sections A and B. Standing rule: no questions to
the user; every open point is decided here, taking the recommended option. Branch
`feature/fleet-delivery-sale`; ADR 0020.

## D1. Plan

1. Domain (`Aircraft`): states `IN_DELIVERY` and `SOLD`; `deliveryDueAt`, `soldAt`;
   `confirmPayment` of the purchase now schedules the delivery (`AircraftDeliveryScheduled`);
   `deliver(now)` (domain re-check of state and due time, then `AircraftDelivered` with the 6a
   payload); `saleValue(clock, now)` and `sell(minValue, requestId, clock, now)`
   (`AircraftSold` + `AircraftSaleCreditRequested` → `wallet.CreditRequested` reason
   `aircraft.sale`). Pure formula in `SaleRules`, delivery times in the value object
   `DeliveryTimes`. Agent 2's parts (`assignTo`, reassign, `reschedule`) are left alone.
2. Persistence: fleet `V5__aircraft_delivery_and_sale.sql`; repository method
   `findDeliveryDueForUpdateSkipLocked(now, limit)` (native `FOR UPDATE SKIP LOCKED`).
3. Job `fleet.delivery` (`DeliveryJob` + `DeliveryService`), registered in `SchedulingConfig` with
   `JobSchedules.jitteredInitialDelay`.
4. Sale use cases: `GetSaleQuoteQuery`, `SellAircraftUseCase`; HTTP `GET …/sale-quote`,
   `POST …/sale`; `fleet.sale_value_changed` → 409.
5. home-view `V7__home_fleet_on_order.sql`; `HomeFleet` gets `onOrder`; handlers for
   `AircraftDeliveryScheduled`, `AircraftDelivered` (also `onOrder − 1`), `AircraftSold`;
   `fleet.onOrder` in the dashboard.
6. ADR 0020, ARCHITECTURE.md section 7 event rows, tests, `DONE-delivery.md`.

## D2. New lock sites and jobs (for Agent 2's ADR 0019 inventory rows)

Agent 2 owns the ADR 0019 inventory rows for both fleet agents, so the rows are listed here.

| service | lock site | protects | mechanism | kind |
|---|---|---|---|---|
| fleet | `AircraftSpringDataRepository.findDeliveryDueForUpdateSkipLocked` (via `AircraftRepository.findDeliveryDueForUpdateSkipLocked(now, limit)`) | delivery claim: each `IN_DELIVERY` aircraft due at `now` is delivered by exactly one replica | native `SELECT … WHERE status = 'IN_DELIVERY' AND delivery_due_at <= :now ORDER BY delivery_due_at, aircraft_id LIMIT :limit FOR UPDATE SKIP LOCKED`; index `ix_aircraft_delivery_due`; domain re-check `deliver(now)` | queue/claim |
| fleet | `SellAircraftService.sell` → `AircraftSpringDataRepository.findByIdForUpdate` | sale against assignment, cabin change, check request and the wallet listener on the same aircraft; the price guard (compare-and-set on `minValue`) runs under this lock | `PESSIMISTIC_WRITE` (existing site, new caller); backstops `ux_money_request_pending` and new `ux_money_request_sale` (one sale per aircraft) | existing row |
| fleet | `HandleWalletAnswerService` (existing site, new effect) | purchase paid → `IN_DELIVERY` | `PESSIMISTIC_WRITE` (unchanged) | existing row |
| home-view | `HomeFleetPersistenceAdapter.lockForProjection` (existing site, new callers `aircraftDeliveryScheduled`, `aircraftSold`) | fleet counters incl. `on_order` | advisory xact lock `home.fleet:<playerId>` (unchanged) | projection row may be absent |

| job | lease | interval | claim |
|---|---|---|---|
| fleet `DeliveryJob` | `fleet.delivery` (`JobSchedules.leaseDuration(interval)` = 2 × interval, at most 5 min) | `app.fleet.delivery-check-interval`, default 15 s | `findDeliveryDueForUpdateSkipLocked(now, 25)` inside `DeliveryService.deliverDueBatch`; domain re-check `deliver(now)`; at most 40 batches per run; lease released in `finally` |

Every class takes one lock only (the aircraft row, or the player's projection lock), so there is no
new lock order to document.

## D3. Delivery times: property names

`app.fleet.delivery.light` (model category 1–4, default `10m`), `app.fleet.delivery.medium`
(5–7, `30m`), `app.fleet.delivery.heavy` (8–10, `60m`). Plain names bind cleanly to a record
(`category-1-to-4` does not). A missing key takes its default. A duration must not be negative; zero
is allowed (delivered at the next job run), which tests may use. Domain value object
`DeliveryTimes(light, medium, heavy)` with `durationFor(RunwayCategory)`, passed into
`confirmPayment` by `HandleWalletAnswerService`.

## D4. `confirmPayment` takes the delivery times

`confirmPayment(requestId, deliveryTimes, now)`: only a paid purchase needs them. `deliveryDueAt =
now + duration` (the payment's instant is `paidAt`). `PaymentOutcome.DELIVERED` and
`HandleWalletAnswerUseCase.Outcome.DELIVERED` become `DELIVERY_SCHEDULED` (a paid purchase no longer
delivers). The test helper `Fixtures.delivered` now pays and then calls `deliver`.

## D5. Delivered instant and the wear clock

`deliver(now)` sets `deliveredAt = now` (the job's instant, not `deliveryDueAt`) and starts the wear
and age clock there, as the brief says ("at the real delivery instant"). `deliveryDueAt` is cleared
(API: null once delivered). The domain re-check refuses (returns `false`) when the aircraft is not
`IN_DELIVERY` or `now < deliveryDueAt`.

## D6. The SALE money request is settled at once

The sale records a `MoneyRequest` with purpose `SALE` (wallet reason `aircraft.sale`) in state
`PAID` with `resolvedAt = now`. Reasons: the credit cannot be rejected and fleet does not consume
`WalletCredited`, so a `PENDING` sale request would never resolve and the payment-timeout job would
expire it. `PAID` keeps every 6a rule intact (at most one pending request; refund only for
`EXPIRED`). Considered: a new state `SENT` (rejected: one more state in the domain, DB checks and
every switch, for no behaviour). Backstop: unique index `ux_money_request_sale` (one sale per
aircraft). Invariant: `SOLD` exactly when the aircraft has a sale request.

## D7. Sale value arithmetic

`value = floor(price × factor × (1 − wear/200))` computed exactly in `long`:
`price × factorPercent × (200 − wear) / 20,000` with `factorPercent` 80/70/60/50/40 for bands 1–5,
`wear` = whole percent (`wearPercent`, 0..100). Parts value `price / 10`. Result
`max(value, partsValue)`. Price = the aircraft's own `price` (its purchase snapshot).
With the brief's factors the lowest value is 20 % of the price (band 5, 100 % wear), so the 10 %
floor never binds today; it is implemented and tested as a guard (every band × every wear % ≥ the
floor) for future factor changes. Not a deviation: the formula is the brief's.

## D8. Guards and their order

`sell`: not `IN_SERVICE` → `fleet.aircraft_not_in_service`; assigned → `fleet.aircraft_assigned`;
pending money request → `fleet.payment_pending`; value below `minValue` →
`fleet.sale_value_changed` (409). `saleValue` (the quote) only needs `IN_SERVICE` (an assigned
aircraft can be quoted, not sold). `IN_DELIVERY` blocks assign, cabin change, check and sale through
the existing `requireInService` guard, so Agent 2's `assignTo` needs no change.

## D9. `minValue` validation

`minValue` is required and `>= 0` (`request.invalid` 400 otherwise). `0` means "any price".

## D10. Sold aircraft in the API

`GET /api/fleet/aircraft` leaves `SOLD` out (filtered in `GetFleetService`). `GET
/api/fleet/aircraft/{id}` still returns a sold aircraft with status `SOLD` (history; the row stays).
A sold aircraft shows wear 0 and age band 1, like any aircraft that is not in service.

## D11. Home `on_order` floor

`AircraftDelivered` decrements `on_order` but never below 0, silently: deliveries of aircraft paid
before round 6 (no `AircraftDeliveryScheduled`) hit the floor legitimately, so this is not reported
as `CLAMPED` (that WARN stays for the `0 <= unassigned <= aircraft` invariant). `AircraftSold`:
aircraft −1, unassigned −1 with the existing clamp.

## D12. Tests that need Docker are written, not run

Per the standing rules: `FleetDeliveryAndSaleIntegrationTest` (two delivery-job instances deliver
each aircraft once; concurrent sale and assignment; V5 on seeded 6a rows) and the home-view Kafka
test are written for CI. The existing `FleetServiceIntegrationTest` gets a 1 s delivery time and
runs the delivery job while it waits for `IN_SERVICE`.
