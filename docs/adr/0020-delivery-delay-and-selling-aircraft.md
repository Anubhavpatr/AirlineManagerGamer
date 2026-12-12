# ADR 0020: Delivery delay and selling aircraft (fleet, Home)

- Status: accepted
- Date: 2026-12-12
- Amends: [ADR 0011](0011-fleet-context.md) (state machine, money request purposes, wallet answer
  handling), [ADR 0012](0012-runway-category-and-home-fleet.md) (Home fleet counters, response v1
  gains `fleet.onOrder`, additive)
- Related: [ADR 0018](0018-outbox-relay-mini-transactions.md), [ADR 0019](0019-database-coordination-and-job-leases.md)
- Contract: [round 6 brief](../next/round-6-brief.md), sections A and B
- Decision log: [agent-delivery.md](../decisions/agent-delivery.md)

## Context

In phase 6a an aircraft is in service the moment its purchase is paid, and a player can never get
rid of one. Round 6 makes the fleet something the player plans: an order arrives after a delay, and
an aircraft that is no longer wanted can be sold for a value that falls with age and wear.

## Decision

### 1. State machine

```
PENDING_PAYMENT ──purchase paid──► IN_DELIVERY ──delivery due──► IN_SERVICE ──sold──► SOLD
       ├──purchase rejected──────► CANCELLED
       └──payment timeout────────► CANCELLED
```

- `IN_DELIVERY` (new): paid, travelling to the player until `deliveryDueAt`.
- `SOLD` (new, final): sold to the market; the row stays for history.
- Cancel, refund and payment timeout are unchanged. Aircraft already `IN_SERVICE` stay so (V5 does
  not touch rows).
- `IN_DELIVERY` blocks assignment, cabin change, check request and sale with
  `fleet.aircraft_not_in_service` (409): they all go through the existing "in service" guard, so the
  assignment code (Agent 2) needs no change. Wear and age stay at 0 / band 1 until delivery.
- Aggregate invariants (each a DB `CHECK` too): `deliveredAt` exactly for `IN_SERVICE` and `SOLD`;
  `deliveryDueAt` exactly for `IN_DELIVERY`; `soldAt` exactly for `SOLD`; a sold aircraft has exactly
  one `SALE` money request; an assigned aircraft is `IN_SERVICE` (V1, unchanged).

### 2. Delivery times, real time

`app.fleet.delivery.light` (model category 1–4, default 10 min), `.medium` (5–7, 30 min),
`.heavy` (8–10, 60 min); a missing key takes its default, negative is refused, zero is allowed
(tests). Domain value object `DeliveryTimes`. When the purchase debit is confirmed,
`deliveryDueAt = paidAt + duration(model category)` and `fleet.AircraftDeliveryScheduled` is
recorded. Durations are **real time**, also in a fast game world (source: the reference game keeps
delivery in real time in its fast mode). The wear and age clock starts at the real delivery instant
(`deliver(now)` sets `deliveredAt = now`, not `deliveryDueAt`, because the job may run a little
later).

### 3. The delivery job

`DeliveryJob`, lease `fleet.delivery`, every `app.fleet.delivery-check-interval` (default 15 s),
registered in `SchedulingConfig` with `JobSchedules.jitteredInitialDelay`. Per run: take the lease
(2 × interval, at most 5 min), then up to 40 mini transactions (`DeliveryService.deliverDueBatch`),
each claiming at most 25 rows with `findDeliveryDueForUpdateSkipLocked(now, 25)`:

```sql
SELECT * FROM aircraft WHERE status = 'IN_DELIVERY' AND delivery_due_at <= :now
ORDER BY delivery_due_at, aircraft_id LIMIT :limit FOR UPDATE SKIP LOCKED
```

(partial index `ix_aircraft_delivery_due`). Each claimed aircraft is re-checked by the domain
(`deliver(now)`: still `IN_DELIVERY` and due) before it changes, saved, and its
`fleet.AircraftDelivered` goes to the outbox in the same transaction. The lease is released in
`finally`. Correctness does not depend on the lease: two replicas claim disjoint rows.

### 4. Sale value

```
value      = floor(price × ageFactor(ageBand) × (1 − wear% / 200)), at least partsValue
partsValue = floor(price × 0.10)
ageFactor  = 0.80, 0.70, 0.60, 0.50, 0.40 for age bands 1..5
```

`price` is the aircraft's own purchase price (its snapshot), never the current catalogue. Computed
exactly in `long` (`SaleRules`): `price × factor% × (200 − wear%) / 20,000`. With these factors the
lowest value is 20 % of the price, so the 10 % floor does not bind today; it is kept (and tested) as
a guard for future factor changes.

### 5. Selling, with a price guard

- `GET /api/fleet/aircraft/{id}/sale-quote` → `200 { value, partsValue, ageBand, wear }`. Read
  without locks; `IN_SERVICE` only (an assigned aircraft can be quoted).
- `POST /api/fleet/aircraft/{id}/sale { minValue }` → `202 { aircraftId, value, requestId }`.
  `minValue` is required and `>= 0` (`400 request.invalid`).
- **Compare-and-set under the row lock.** `SellAircraftService` loads the aircraft with
  `PESSIMISTIC_WRITE`, recomputes the value and refuses with `409 fleet.sale_value_changed` when it is
  below `minValue` (the quote went stale: wear or age moved on). The client re-quotes and asks again.
- Guards, in this order: not `IN_SERVICE` → `409 fleet.aircraft_not_in_service`; assigned →
  `409 fleet.aircraft_assigned`; a money request pending → `409 fleet.payment_pending`; value below
  `minValue` → `409 fleet.sale_value_changed`. Another player's aircraft is `404 fleet.aircraft_not_found`.
- **One transaction, one aggregate.** The aircraft becomes `SOLD` and records a `MoneyRequest` with
  purpose `SALE` (a credit). It records `AircraftSold` → `fleet.AircraftSold` v1 and
  `AircraftSaleCreditRequested` → `wallet.CreditRequested` v1 (reason `aircraft.sale`, CASH) through
  the outbox, the same path refunds use (ADR 0011). The credit cannot be rejected: a failure there is
  a wallet or DLT problem, never an undo of the sale.
- The `SALE` request is stored **settled** (`PAID`, `resolvedAt = now`): fleet does not consume
  `WalletCredited`, so a pending sale request would never resolve and the payment timeout would
  expire it. "At most one pending request" and "refund only for an expired request" stay as in 6a.
  Unique index `ux_money_request_sale` keeps one sale per aircraft (backstop to the row lock).
- A sale and an assignment (or cabin change, check, wallet answer) of the same aircraft serialise
  on the aircraft row: exactly one wins, the other gets a clean 409 (`fleet.aircraft_assigned` for the
  sale, `fleet.aircraft_not_in_service` for the assignment).
- `GET /api/fleet/aircraft` leaves `SOLD` aircraft out; `GET /api/fleet/aircraft/{id}` still shows a
  sold aircraft (status `SOLD`).

### 6. Events (ARCHITECTURE.md section 7)

| Event | Version | Payload |
|---|---|---|
| `fleet.AircraftDeliveryScheduled` (new) | 1 | `aircraftId`, `playerId`, `modelId`, `registration`, `deliveryDueAt` |
| `fleet.AircraftDelivered` | 1, unchanged | now fires at the real delivery (by the job), not at payment |
| `fleet.AircraftSold` (new) | 1 | `aircraftId`, `playerId`, `modelId`, `registration`, `value`, `requestId` |
| `wallet.CreditRequested` | 1, unchanged | new reason `aircraft.sale` |

No breaking change: `AircraftDelivered` keeps its payload, so Home and every other consumer keep
working; it only arrives later. All on `fleet.aircraft.events.v1`, key `playerId`.

### 7. Home (home-view `V7`)

`home_fleet.on_order` (`INTEGER NOT NULL DEFAULT 0`, `CHECK >= 0`). Through the inbox and the
player's advisory lock (`lockForProjection`), as the other fleet handlers:

| Event | Effect |
|---|---|
| `fleet.AircraftDeliveryScheduled` | on order +1 |
| `fleet.AircraftDelivered` | aircraft +1, unassigned +1 (6a), on order −1, never below 0 |
| `fleet.AircraftSold` | aircraft −1, unassigned −1 (only an unassigned aircraft can be sold) |

The on-order floor is **silent** (not a `CLAMPED` WARN): an aircraft paid before round 6 is
delivered without a schedule event. One aircraft's schedule always reaches the topic before its
delivery (the delivery needs the committed `IN_DELIVERY` row, and the outbox keeps one key's events
in order), so for round 6 aircraft the floor never hides a real count. The aircraft/unassigned clamp
and its WARN are unchanged. The dashboard's `fleet` gains the additive field `onOrder`:

```json
"fleet": { "aircraft": 3, "unassigned": 1, "onOrder": 2 }
```

### 8. Storage (fleet `V5`)

`aircraft.delivery_due_at`, `aircraft.sold_at`; the unnamed V1 checks on `status` and
`delivered_at` are dropped by content (a `DO` block on `pg_constraint`, because their generated
names are not reliable) and replaced by named checks `ck_aircraft_status`, `ck_aircraft_delivered`,
`ck_aircraft_delivery_due`, `ck_aircraft_sold`; the purpose check gains `SALE`
(`ck_money_request_purpose`). Indexes: `ix_aircraft_delivery_due (delivery_due_at, aircraft_id)
WHERE status = 'IN_DELIVERY'` (the job's claim) and unique `ux_money_request_sale (aircraft_id)
WHERE purpose = 'SALE'`; `ux_money_request_pending` (V1) still allows one pending request.

## Lock sites (for the ADR 0019 inventory; rows added by Agent 2)

| Site | Protects | Mechanism |
|---|---|---|
| `findDeliveryDueForUpdateSkipLocked` | each due aircraft is delivered by one replica | `FOR UPDATE SKIP LOCKED`, domain re-check |
| `SellAircraftService` → `findByIdForUpdate` | sale vs. assignment, cabin, check, wallet answer; the price guard | `PESSIMISTIC_WRITE`; `ux_money_request_sale`, `ux_money_request_pending` backstops |
| home-view `HomeFleetPersistenceAdapter.lockForProjection` (new callers) | `on_order` and the counters | advisory xact lock `home.fleet:<playerId>` |

Every class takes one lock; no new lock order.

## Considered and rejected

- **Deliver at `deliveryDueAt` exactly** (back-dating `deliveredAt`): rejected; the brief starts the
  wear clock at the real delivery instant, and a back-dated instant could fall before the job's
  claim.
- **A `PENDING` sale request answered by `WalletCredited`**: rejected; fleet would need a new
  listener branch and a timeout exemption for a credit that cannot fail (see 5).
- **A new request state `SENT`**: rejected; one more state in the domain, the database and every
  switch, with no behaviour of its own.
- **Selling an assigned aircraft by unassigning it first**: rejected by the brief (two events from a
  sale, and Home's `unassigned −1` would be wrong).
- **Polling game time for delivery**: rejected; delivery is real time by design.

## Left out (brief: out of scope)

Skipping the delivery wait with premium currency (needs a non-cash debit; shop and currencies work),
the player-to-player auction (needs an auction aggregate, a lease job to close auctions and
anti-abuse limits), leasing, sale fees.

## Consequences

- A purchase now produces `AircraftOrdered`, `AircraftDeliveryScheduled` and, minutes later,
  `AircraftDelivered`. Consumers that treated `AircraftDelivered` as "paid" must read
  `AircraftDeliveryScheduled` for that (no current consumer does).
- The Home fleet counter shows an aircraft only once delivered; `onOrder` covers the wait.
- `aircraft_money_request` gains one row per sale.
- With a 15 s check interval an aircraft arrives up to about 15 s (plus jitter) after its due time.
