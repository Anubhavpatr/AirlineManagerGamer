# DONE: fleet agent, round 11 (multiple-aircraft orders, purchase discount)

Branch `feature/fleet-orders` (not pushed). Contract: `docs/next/round-11-brief.md` Part 2, F-a to F-d.
Decisions: `docs/decisions/agent-fleetorders.md`. ADR: `docs/adr/0039-multiple-aircraft-orders.md`.

## Built

- **Fleet `V8__aircraft_orders.sql`**: `aircraft_order` with exactly the F-b columns (checks: status list,
  `total = quantity × unit_price`, quantity 1..10, `created <= quantity`, aircraft only on a paid order,
  `COMPLETED` only at `quantity`, `resolved_at` exactly when answered, refund only when timed out; `request_id`
  and `refund_request_id` UNIQUE; FK to `aircraft_model`; claim indexes) and `purchase_discount_cap`.
- **Domain**: `PurchaseDiscount` (`discountBp(n, capBp) = min(capBp, 150 × (n − 1))`, floor rounding, 1..10,
  base cap 600), `OrderQuote`, `PurchaseDiscountCap` (largest wins), the `AircraftOrder` aggregate
  (`PAYMENT_PENDING → PAID → COMPLETED`, `REJECTED`, `TIMED_OUT`, late-debit refund once), v5 ids
  `order:<orderId>:<n>` (`NameBasedUuid`), `Aircraft.fromPaidOrder` (already paid, `IN_DELIVERY` with the
  existing delivery rule, `AircraftOrdered` then `AircraftDeliveryScheduled`).
- **Saga**: `POST /api/fleet/orders` writes the order and one `wallet.DebitRequested` `aircraft.purchase` for the
  total through the outbox; `HandleWalletAnswerService` falls back to the order when no aircraft made the
  request (`ORDER_PAID`, `ORDER_REJECTED`, `REFUND_REQUESTED` with `aircraft.refund`).
- **Job `fleet.order-fulfilment`** (`OrderFulfilmentJob`, `OrderFulfilmentService`): lease, claim ≤ 25 `PAID`
  orders `FOR UPDATE SKIP LOCKED` (keyset), one mini transaction per aircraft (order `SKIP LOCKED`, domain
  re-check, registration lock, insert-only aircraft with the v5 id, `created += 1`), ≤ 40 aircraft per run,
  `app.fleet.order-fulfilment-interval` (default `PT15S`), `jitteredInitialDelay`, release in `finally`.
- **Timeout**: `fleet.payment-timeout` has a second claim on orders (≤ 25, ≤ 40 batches, domain re-check).
- **Cap replica**: the research listener reads `PURCHASE_DISCOUNT_CAP_BP` (largest valid value of the event;
  absent/unknown kinds and invalid values ignored); `UnlockModelsService` inserts `ON CONFLICT DO NOTHING`,
  locks `PESSIMISTIC_WRITE`, raises if larger; one inbox row per event with the aircraft unlocks.
- **HTTP**: `AircraftOrderController`: quote (200), POST (202), GET order (200) with the F-c bodies; errors
  `fleet.invalid_quantity` 400, `fleet.invalid_cabin` 400, `fleet.model_not_found` 404, `fleet.model_locked` 409,
  `fleet.order_not_found` 404. `POST /api/fleet/aircraft` unchanged. `READY-orders-api.md` committed.
- **Compose**: fleet-service `APP_FLEET_ORDERFULFILMENTINTERVAL: ${FLEET_ORDER_FULFILMENT_INTERVAL:-PT15S}` only.
- **Docs**: ADR 0039; ADR 0019 job row, payment-timeout row extended, five lock-site rows; feature inventory
  row 38 done (row 6 note).
- Merged `feature/services` (research `V2` and its provider pact methods), no conflicts.

## Verified locally

- `./gradlew :services:fleet-service:build`: **passes** (unit, web slice, ArchUnit, `CoordinationSourceRulesTest`,
  `NoRemoteCallInTransactionRulesTest`, Pact provider tests).
- `./gradlew pactConsumerTests`: run **twice**; the first run added the new interaction to
  `contracts/pacts/fleet-service-research-service.json` (committed), the second changed nothing in content
  (Windows rewrites every file with CRLF; git sees no content change).
- `./gradlew :services:research-service:test --tests "*ResearchMessagePactProviderTest*"`: passes with the new
  fleet interaction.

## Pact pairs

| Consumer ← provider | Interaction | Consumer test | Provider verification |
|---|---|---|---|
| fleet ← research | `research.ResearchCompleted v1: purchase discount cap` | fleet `ResearchEventsPactTest.aPurchaseDiscountCapRaisesTheCap` | research `ResearchMessagePactProviderTest.purchaseDiscountCap` (services agent) |
| wallet ← fleet | `wallet.DebitRequested v1: aircraft.purchase in CASH`, `wallet.CreditRequested v1: aircraft.refund in CASH` (unchanged) | wallet (existing) | fleet `FleetMessagePactProviderTest` (existing); `OrderMessagesTest` proves the order messages equal them |
| web ← fleet | interactions by the frontend agent | `fleetApi.pact.test.ts` (frontend agent) | fleet `WebHttpPactProviderTest` states: `… sees the catalogue` (quote, order accepted, unknown order id 404), `… sees a model locked by research`, `… cannot order some aircraft`, new `… has an order being paid`, `… has a completed order` |

## Tests written

- Domain (no Spring): `PurchaseDiscountTest` (n = 1, 2, each cap's edge and above, rounding, quantity bounds,
  cap replica), `AircraftOrderTest` (states, refund once, one aircraft per step, `COMPLETED` at quantity, v5
  ids, invariants, `fromPaidOrder`).
- Application with fakes: `AircraftOrderUseCasesTest` (quote and cap, order paid / rejected / timed out /
  answered late, fulfilment one per step with the lock order, resumed after a crash with no duplicate, PK
  backstop, held elsewhere, claim paging, cap replicated once with the largest winning).
- Adapters: `AircraftOrderControllerTest`, `ResearchEventsListenerTest` (cap cases), `OrderMessagesTest`,
  `OrderFulfilmentJobTest`, `JobsTest` (second claim).

## Needs CI (not verified locally: no Docker by rule)

- `AircraftOrderMigrationTest` (V8 on existing rows and its constraints).
- `FleetOrdersIntegrationTest` (an order of 3 paid once with three aircraft `IN_DELIVERY`; **four parallel
  fulfilment runners create each of 36 aircraft once**; rejection; timeout and late-debit refund; cap from a
  research event, largest wins; quantity 11 → 400).
- The existing fleet Testcontainers tests (`FleetServiceIntegrationTest`, `FleetDeliveryAndSaleIntegrationTest`,
  `ModelUnlockMigrationTest`, `ScheduledDepartureMigrationTest`) with the changed constructors.
- The e2e smoke (integrator): CI env `FLEET_ORDER_FULFILMENT_INTERVAL=PT5S` (the integrator adds it).
- The frontend web pact (`web-fleet-service.json`) against the new provider states once the frontend agent
  commits it.

## Deviations, with reasons

- **Two aggregates in one fulfilment step** (the order and its new aircraft): prescribed by F-b ("one mini
  transaction per order and aircraft"); committing both together is what makes a crash between two aircraft
  safe. Documented in ADR 0039.
- **Registration lock between the order row and the aircraft row**: F-b gives "the order row, then the new
  aircraft row"; a new aircraft needs a unique registration, guarded by the existing `fleet.registration`
  advisory xact lock, taken after the order row. Documented in ADR 0019 and ADR 0039.
- **Per-aircraft purchase request id** v5 `order:<orderId>:<n>:purchase` (settled, never sent to the wallet):
  the money-request PK is global, so the order's request id cannot be stored per aircraft. `AircraftOrdered`
  still carries the order's request id as F-b says.
- **Provider states answer from the request** (argument-driven stubs) instead of fixed examples, because the
  frontend agent picks the example values; fixed answers are listed in `READY-orders-api.md`.
- **ARCHITECTURE.md section 7** not touched: the `ResearchCompleted` rows belong to the services agent; fleet's
  new reading (`PURCHASE_DISCOUNT_CAP_BP`) is in ADR 0039. The integrator may add fleet to the consumers of
  that effect kind.
