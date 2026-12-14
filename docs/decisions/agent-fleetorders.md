# Decision log: fleet agent, round 11 (multiple-aircraft orders, purchase discount)

Branch `feature/fleet-orders`. Contract: `docs/next/round-11-brief.md` Part 2 (F-a to F-d). Standing
rules: no questions to the user, every (Recommended) option taken, decisions logged here.

## Plan

### Aggregate `AircraftOrder` (fleet domain, table `aircraft_order`, V8)

```
PAYMENT_PENDING ──WalletDebited──► PAID ──fulfilment (quantity steps)──► COMPLETED
       ├──WalletDebitRejected────► REJECTED
       └──payment timeout────────► TIMED_OUT ──late WalletDebited──► (refund requested once)
```

- Fields exactly as F-b: `order_id, player_id, model_id, economy, business, first, quantity, unit_price,
  discount_bp, total, request_id UNIQUE, status, created, requested_at, resolved_at, refund_request_id`.
- `AircraftOrder.place(...)` computes the quote (`OrderQuote.of(model, quantity, capBp)`), checks the
  quantity (1..10, `fleet.invalid_quantity`) and the cabin (`fleet.invalid_cabin`) and records
  `AircraftOrderPaymentRequested` → `wallet.DebitRequested` `aircraft.purchase` for `total` under the
  order's `request_id` (one debit for the whole order).
- `confirmPayment` → `PAID`; on a `TIMED_OUT` order the first late debit records
  `AircraftOrderRefundRequested` → `wallet.CreditRequested` `aircraft.refund` (refund id v5
  `order:<orderId>:refund`); repeats change nothing. `rejectPayment` → `REJECTED`.
  `expireOverduePayment(now, timeout)` → `TIMED_OUT` (domain re-check of the claim).
- Fulfilment step: `nextAircraftId()` = v5 `order:<orderId>:<n>` with `n = created + 1` (1-based);
  `recordAircraftCreated(id)` re-checks `PAID` and `created < quantity`, `created += 1`, `COMPLETED` at
  `quantity`. `aircraftIds()` is derived from `created` (no extra table).
- The new aircraft: `Aircraft.fromPaidOrder(...)`, starting `IN_DELIVERY` with the existing
  `DeliveryTimes` rule, its purchase money request recorded `PAID` at once under v5
  `order:<orderId>:<n>:purchase` (the money-request PK is global, so the order's request id cannot be
  repeated per aircraft), price = `unitPrice`; events `AircraftOrdered` (price `unitPrice`,
  `requestId` = the order's request id, as F-b says) then `AircraftDeliveryScheduled`. No
  `AircraftPaymentRequested`: the aircraft is already paid.

### Lock order (R4)

- Fulfilment mini transaction: **the order row** (`FOR UPDATE SKIP LOCKED`), then the player's
  registration advisory xact lock (`fleet.registration`, the existing lock that keeps registrations
  unique; needed because the new aircraft needs a registration), then **the new aircraft row** (insert;
  PK = v5 id is the backstop against a duplicate).
- Wallet answer: the aircraft lookup by request id first (existing, `PESSIMISTIC_WRITE`); only when no
  aircraft made the request, the order by request id (`PESSIMISTIC_WRITE`). One row is changed.
- Payment timeout: aircraft claim (existing) then, in separate mini transactions, the order claim
  (`FOR UPDATE SKIP LOCKED`, <= 25). Never both in one transaction.
- Cap replica: `INSERT … ON CONFLICT DO NOTHING`, then `PESSIMISTIC_WRITE` on `purchase_discount_cap`;
  in the same transaction as the inbox row and the (lock-free) unlock rows.

### ADR 0019 rows (to add)

Job `fleet.order-fulfilment`; lock sites `AircraftOrderSpringDataRepository.claimPaidSkipLocked`,
`findByIdForUpdateSkipLocked`, `findOverdueForUpdateSkipLocked`, `findByRequestIdForUpdate`,
`PurchaseDiscountCapSpringDataRepository.insertIfAbsent` + `findByIdForUpdate`; the payment-timeout row
gains the order claim.

## Decisions

1. **Order request id** is a fresh random UUID stored in `request_id` (UNIQUE), not the order id: F-b
   lists both columns separately. The wallet echoes it; fleet finds the order by it.
2. **Wallet answers**: the existing `HandleWalletAnswerService` keeps its single inbox row and falls back
   to the order when no aircraft made the request (one transaction, one changed row, one inbox entry).
   New outcomes `ORDER_PAID`, `ORDER_REJECTED`; a late debit on a timed-out order reuses
   `REFUND_REQUESTED`.
3. **Cap replica in the research listener**: `ResearchCompletedFact` gains an optional
   `discountCapBp`; `UnlockModelsService` applies unlocks and the cap in one transaction with one inbox
   row (two use cases would each try to mark the same event id). The listener calls the use case when an
   event carries an aircraft unlock **or** a cap. Several cap effects in one event: the largest valid
   one. Invalid values (absent, not an integral number, <= 0, > 10,000) are ignored and logged.
4. **Effective cap** = `max(600, stored)`: a research total below the base never lowers it; the row is
   inserted with the base 600 and `completed_at` NULL, then raised under the row lock when larger.
5. **Registration** of an order's aircraft: random like single purchases, under the existing per-player
   registration advisory lock (taken after the order row lock, before the insert).
6. **Fulfilment claim**: a short claim transaction (`status = 'PAID' AND order_id > :after ORDER BY
   order_id LIMIT 25 FOR UPDATE SKIP LOCKED`, keyset), then one mini transaction per aircraft that
   re-locks the order with `SKIP LOCKED` (held elsewhere = skipped until next run), as banking's
   `InstallmentJob`. At most 40 aircraft per run (counting created aircraft).
7. **Quote/POST validation order**: quantity (400), then model (404), then cabin (400, POST only), then
   research gate (409). A missing or non-integer `quantity` is `fleet.invalid_quantity` (parsed in the
   controller, not by Spring binding, so the code is stable).
8. **Model snapshot at fulfilment** comes from the catalogue at fulfilment time (the model id is stored
   on the order; models are never removed). If a model vanished, the step fails and the job retries next
   run (logged), never silently drops the order.
9. **Web pact provider states** use argument-driven Mockito answers (the frontend agent chooses the
   example values): the quote is computed by the real `OrderQuote` from `Fixtures`, the order view
   echoes the request; error states throw for the frozen error cases.
10. **Fulfilment writes two aggregates** (the order and a new aircraft) in one mini transaction: this is
    what F-b prescribes ("one mini transaction per order and aircraft"), and it is what makes a crash
    between two aircraft safe (aircraft and `created` commit together). Documented in ADR 0039.
11. **Merge of `feature/services`**: `READY-research.md` was already on that branch at step 3, so it was merged
    at once (`git merge --no-ff`, no conflicts); no polling was needed. The research provider method for
    `research.ResearchCompleted v1: purchase discount cap` verifies the new fleet consumer interaction.
12. **Wallet ← fleet pact**: no new interaction. `OrderMessagesTest` asserts that the order's debit and refund
    map to outbox messages equal to the aircraft's `AircraftPaymentRequested` / `AircraftRefundRequested`
    (the events `FleetMessagePactProviderTest` uses for the two existing descriptions).
13. **Line endings**: `pactConsumerTests` rewrites every pact file with CRLF on Windows; only
    `fleet-service-research-service.json` changed in content, the rest was restored (git normalises to LF).
