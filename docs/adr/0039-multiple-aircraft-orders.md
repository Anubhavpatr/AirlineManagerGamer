# ADR 0039: Multiple-aircraft orders, the purchase discount and its cap

- Status: accepted
- Date: 2026-12-15
- Builds on: [ADR 0011](0011-fleet-context.md) (fleet, the purchase saga),
  [ADR 0018](0018-outbox-relay-mini-transactions.md) (outbox),
  [ADR 0019](0019-database-coordination-and-job-leases.md) (locks, jobs, leases),
  [ADR 0020](0020-delivery-delay-and-selling-aircraft.md) (delivery delay, `IN_DELIVERY`),
  [ADR 0028](0028-research-upstream-unlocks-and-discounts.md) (research effects, unlock replica),
  [ADR 0033](0033-pact-contract-testing.md) and [ADR 0034](0034-frontend-pacts-and-broker.md) (pacts).
- Contract: `docs/next/round-11-brief.md` Part 2, F-a to F-d (frozen).

## Context

**(source)** Buying several aircraft at once gives a discount that grows by a fixed step per extra aircraft up
to a maximum; research raises the maximum, never the step. Fleet bought one aircraft per request: an
`Aircraft` in `PENDING_PAYMENT` with its own `wallet.DebitRequested`, then `IN_DELIVERY` once paid. A discount
needs one price for the whole order and therefore one debit for its total, and the aircraft cannot exist
before that debit is answered without a cancellation path per aircraft.

## Decision

### The discount (F-a, numbers ours)

- `discountBp(n, capBp) = min(capBp, 150 × (n − 1))`, `1 <= n <= 10` aircraft of one model and one cabin per
  order (`fleet.invalid_quantity` otherwise).
- `unitPrice = listPrice − floor(listPrice × discountBp / 10,000)` (the discount is rounded down, so the player
  never pays less than the exact figure), `total = n × unitPrice`.
- Base cap 600 bp. Research `GEN-FLEET-1..3` (services agent's research `V2`) publish
  `PURCHASE_DISCOUNT_CAP_BP` with the player's new **total** (800 / 1,000 / 1,200).
- Domain: `PurchaseDiscount` (the rule), `OrderQuote` (a priced order), `PurchaseDiscountCap` (the replica row,
  largest wins, effective cap never below 600).

### The cap replica

`purchase_discount_cap(player_id PK, cap_bp, completed_at)` (fleet `V8`). The research listener reads every
`PURCHASE_DISCOUNT_CAP_BP` effect of a `ResearchCompleted` v1 (no ref; `value` an integer 1..10,000; the largest
valid one of the event counts; anything else is ignored and logged; `track` is not read). It joins the aircraft
unlocks in **one** use case (`UnlockModelsService`) so the event keeps one inbox row: the row is inserted with
the base cap `ON CONFLICT DO NOTHING`, locked `PESSIMISTIC_WRITE`, and raised only if the new total is larger.
Order and duplicates therefore do not matter. Quotes and orders read the cap without a lock (it only grows).

### The order (F-b): aggregate `AircraftOrder`, table `aircraft_order` (V8)

```
PAYMENT_PENDING ──WalletDebited──► PAID ──fulfilment, one aircraft per step──► COMPLETED (created = quantity)
       ├──WalletDebitRejected────► REJECTED
       └──payment timeout────────► TIMED_OUT ──late WalletDebited──► refund requested once
```

- `POST /api/fleet/orders` checks quantity, model, cabin and the research gate (fleet's unlock replica, no
  remote call), then writes the order and **one** `wallet.DebitRequested` (`aircraft.purchase`, the total)
  under the order's `request_id` through the outbox, in one transaction without a lock (a new row, random id).
- Wallet answers: `HandleWalletAnswerService` looks for an aircraft with the request id first (unchanged), then
  for an order (`PESSIMISTIC_WRITE` by `request_id`). One inbox row, one changed row. A debit on a `TIMED_OUT`
  order requests `wallet.CreditRequested` `aircraft.refund` once (refund id v5 `order:<orderId>:refund`,
  stored in `refund_request_id`).
- No new events and no new wallet reasons: `AircraftOrderPaymentRequested` and `AircraftOrderRefundRequested`
  map to exactly the messages the single-aircraft saga sends (`OrderMessagesTest` checks the equivalence), so
  the existing wallet ← fleet interactions cover them.

### Fulfilment: job `fleet.order-fulfilment`

- Lease `fleet.order-fulfilment` (`JobSchedules.leaseDuration(interval)`), interval
  `app.fleet.order-fulfilment-interval` (default `PT15S`; compose `FLEET_ORDER_FULFILMENT_INTERVAL`), jittered
  initial delay, lease released in `finally`.
- A short claim transaction takes up to 25 `PAID` order ids (`FOR UPDATE SKIP LOCKED`, keyset by order id).
  Then **one mini transaction per aircraft**: the order again `FOR UPDATE SKIP LOCKED` (held elsewhere =
  skipped until the next run), domain re-check `created < quantity` (`hasAircraftToCreate`), the player's
  registration advisory xact lock (`fleet.registration`, the existing guard of unique registrations), insert
  one `Aircraft` with id v5 `order:<orderId>:<n>` (`n = created + 1`) via an insert-only path (the primary key
  rejects a duplicate instead of updating it), `created += 1`, `COMPLETED` at `quantity`. At most 40 aircraft
  per run.
- **Lock order: the order row, then the registration lock, then the new aircraft row.**
- The aircraft is **already paid**: `Aircraft.fromPaidOrder` starts `IN_DELIVERY` with the existing delivery
  rule (`DeliveryTimes`), price = `unitPrice`, its purchase recorded as a settled money request under v5
  `order:<orderId>:<n>:purchase` (the money-request PK is global, so the order's request id cannot be repeated
  per aircraft; the wallet never sees this id). It records `AircraftOrdered` (price `unitPrice`,
  `requestId` = the order's request id) then `AircraftDeliveryScheduled`; the delivery job then delivers it
  like any other. Home-view, staff and operations see the usual per-aircraft sequence.
- The order and its new aircraft change in the same mini transaction (two aggregates). This is deliberate and
  what the brief prescribes: committing the aircraft and `created` together is what makes a crash between
  two aircraft safe (the next run continues at `created + 1`, and the v5 id plus the primary key make a
  repeated step fail instead of duplicating).

### Timeout

The existing job `fleet.payment-timeout` gets a second claim after the aircraft claim: `PAYMENT_PENDING`
orders requested at or before `now − app.fleet.payment-timeout`, `FOR UPDATE SKIP LOCKED` (≤ 25), domain
re-check `expireOverduePayment`, at most 40 batches per run, in transactions of their own.

### HTTP (F-c)

`GET /api/fleet/orders/quote?modelId=&quantity=`, `POST /api/fleet/orders`, `GET /api/fleet/orders/{orderId}`
as frozen (see `docs/decisions/READY-orders-api.md`). Error codes: `fleet.invalid_quantity` 400 (also a missing
or non-integer quantity), `fleet.invalid_cabin` 400, `fleet.model_not_found` 404, `fleet.model_locked` 409,
`fleet.order_not_found` 404. `POST /api/fleet/aircraft` is unchanged (one aircraft, no discount).

### Pacts (F-d)

- fleet ← research: consumer interaction `research.ResearchCompleted v1: purchase discount cap` in
  `ResearchEventsPactTest` (reads `kind` and an integer `value`); the provider method is research's.
- wallet ← fleet: no new description (see above).
- web ← fleet: provider states in fleet's `WebHttpPactProviderTest` for the frozen strings; the port stubs
  answer from the request's own arguments (the frontend agent chooses the example values).

## Consequences

- One debit per order instead of one per aircraft; a rejected or timed-out order leaves no aircraft behind
  (nothing to cancel).
- The aircraft of an order appear over one or a few job runs (≤ 40 per run), each `IN_DELIVERY` first; clients
  poll the order until `COMPLETED`, `REJECTED` or `TIMED_OUT` (`PAID` keeps polling).
- An order keeps the price it was placed at; a cap raised later applies to later orders only.
- If the catalogue ever loses a model an order names, its step fails and is retried each run (logged); models
  are never removed today.
- Not done: leasing, premium delivery, orders of several models, cancelling a paid order.
