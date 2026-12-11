# ADR 0006: Wallet credit and debit (requests, answers, idempotency)

- Status: accepted
- Date: 2026-12-11
- Completes: [ADR 0003](0003-wallet-context.md), section "Deferred to phase 5"

## Context

ADR 0003 built the `Wallet` aggregate with `credit` / `debit` in the domain, but no use cases,
no integration payloads and no way for another context to ask for money to move. Phase 5 needs
it: opening a route costs cash (network-service saga), and later rewards credit currencies.

Constraints: players must not be able to mint money (no public credit/debit endpoint); a wallet
never goes negative even under concurrent debits; Kafka delivers at least once and askers retry,
so a request must never be applied twice.

## Decision

### 1. Requests come in as commands on the Wallet context's own topic

Wallet-service consumes **`wallet.wallet.commands.v1`** (key `playerId`, consumer group
`wallet-service`, DLT `wallet.wallet.commands.v1.wallet-service.dlt`). Two commands, both in the
standard envelope (section 7 of ARCHITECTURE.md), `eventVersion` 1:

| Command (`eventType`) | Payload (`MoneyRequestV1`) |
|---|---|
| `wallet.DebitRequested` | `requestId` (UUID), `playerId` (UUID), `currency` (`CASH`, `CREDITS`, `PRESTIGE`, `RESEARCH_POINTS`), `amount` (whole units, > 0), `reason` (lowercase dotted code, e.g. `route.open`, max 100 chars) |
| `wallet.CreditRequested` | same fields |

The topic belongs to the Wallet context (open host service): askers send Wallet's published
language, so Wallet never depends on Network's vocabulary (`RouteOpeningRequested` etc.). An asker
writes the command through **its own outbox** with `topic = wallet.wallet.commands.v1`,
`aggregateId = playerId`. Unknown fields are ignored.

There is **no HTTP endpoint** that credits or debits. `GET /api/wallets/me` is unchanged.

### 2. Answers are events on `wallet.wallet.events.v1`

Every request gets exactly one kind of answer, published through the outbox, key `playerId`:

| Event | When | Payload |
|---|---|---|
| `wallet.WalletCredited` v1 | credit applied | `playerId`, `requestId`, `currency`, `amount`, `reason`, `balances` |
| `wallet.WalletDebited` v1 | debit applied | same |
| `wallet.WalletDebitRejected` v1 | balance too low; nothing changed | same, plus `rejectionCode` (`wallet.insufficient_funds`) |

`balances` is the full map after the request (currency name → whole units, every currency), same
shape as `WalletOpened`. Projections replace their copy instead of adding amounts, so they stay
simple and tolerate replays (home-view uses its `wallet_event_at` guard). The asker correlates
the answer by `requestId`.

**Insufficient funds is an outcome, not an error.** `Wallet.debit(...)` returns `DebitOutcome`
and records `WalletDebitRejected`; it no longer throws `InsufficientFundsException` (the class
and its code stay; the code is reused as `rejectionCode`).

### 3. Idempotency: inbox and request log

1. **Inbox** (`processed_event`, by message `eventId`): a redelivered message is dropped silently.
2. **Request log** (`wallet_request`, migration `V2`, by `requestId`): the answer to each request
   is stored in the same transaction as the wallet change. When a request id is seen again (the
   asker retried with a new message), nothing is applied and **the stored answer is published
   again**: same type, same payload, same `occurredAt`, **new `eventId`** (the outbox table needs
   a unique id). A rejected request therefore stays rejected even if the balance has grown since;
   to try again, the asker uses a new request id.
3. A request id reused for a **different** request (other player, kind, currency or amount) is a
   bug of the asker: `wallet.request_id_reused`, not retried, dead-lettered.

Consumers that **add up amounts** (none yet; a future ledger) must de-duplicate by `requestId`,
because a repeated answer has a new `eventId`. Snapshot projections need nothing: a repeated
answer carries the original `occurredAt` and balances, so it is either stale or identical.

### 4. Concurrency

Both use cases load the wallet with `PESSIMISTIC_WRITE` (`findByIdForUpdate`, ADR 0001) **before**
looking up the request log. Concurrent requests for one wallet queue on the row lock, so the
balance check sees every earlier debit, and a repeat of an in-flight request sees its answer once
the first commits. Each use case is one `@Transactional` method: inbox insert, wallet rows,
`wallet_request` row and outbox row commit together or not at all.

### 5. Errors

| Situation | Handling |
|---|---|
| Malformed JSON, unknown command type or version, missing field, unknown currency | not retried → DLT |
| Invalid value (non-UUID id, amount ≤ 0, bad reason), request id reused, balance overflow | `InvariantViolationException`, not retried → DLT |
| No wallet yet for the player (`wallet.not_found`) | retried with backoff (it opens asynchronously after `PlayerCreated`), then DLT |
| Insufficient funds | `WalletDebitRejected` answer, committed normally |

## Consequences

- Network-service (phase 5 saga) sends `wallet.DebitRequested` with `reason = "route.open"` and a
  `requestId` it stores on the route, then waits for `WalletDebited` / `WalletDebitRejected`
  with that `requestId`. It ignores answers to request ids it does not know. If a debit lands in
  the DLT (e.g. no wallet), no answer comes: the saga needs a timeout.
- `wallet_request` grows by one row per request. A retention job (or partitioning by month) is
  needed before it gets large; request ids older than the retention can then be reused by
  mistake without detection.
- The command topic is a new convention: `<context>.<aggregate>.commands.v<major>`, owned and
  declared by the receiving context.
- home-view-service projects `WalletCredited` and `WalletDebited` (ignores `WalletDebitRejected`).
