# ADR 0025: Wallet cash flow (history and summary)

- Status: accepted
- Date: 2026-12-13
- Builds on: [ADR 0003](0003-wallet-context.md) (wallet, currencies),
  [ADR 0006](0006-wallet-credit-debit.md) (requests, answers, the `wallet_request` log),
  [ADR 0018](0018-outbox-relay-mini-transactions.md) and
  [ADR 0019](0019-database-coordination-and-job-leases.md) (no remote call in a transaction, no
  in-memory coordination).
- Decision log: `docs/decisions/agent-cashflow.md`.

Everything marked **(ours)** is our design. The source only says such screens exist.

## Context

The source game has two finance screens (feature inventory, "Managing my finances", #12). The
first lists the money movements of the last days, with flights grouped. The second is a forecast.
The player needs to see where cash went: an aircraft bought, a route opened, an audit, and from
round 7 the daily flight results (`flight.revenue`, `flight.loss`) and studies (`route.study`,
`study.refund`).

The wallet already stores everything the history needs. Every credit and debit request it answers
is written once to `wallet_request` (V2, ADR 0006), with the request id, outcome, currency, amount,
reason, the balances after the request, the rejection code and the time. So the history is a
**read model over an existing table**. It needs no new event, no topic, no change to the
credit/debit flow and no new table.

## Decision

### 1. Two read-only endpoints (ours)

The player comes only from the JWT `sub`. Neither endpoint has a player parameter, so another
player's money cannot be addressed. Both are under `/api/wallets/me`, the prefix the gateway
already forwards (`/api/wallets/**`).

**`GET /api/wallets/me/transactions?currency=CASH&limit=50&before=<cursor>`**

```json
{
  "items": [
    { "requestId": "…", "occurredAt": "2026-12-13T08:15:30.123456Z", "outcome": "DEBITED",
      "amount": -120000, "requestedAmount": 120000, "reason": "route.open", "category": "network",
      "balanceAfter": 4880000, "rejectionCode": null }
  ],
  "nextCursor": "MjAyNi0xMi0xM1Qw…"
}
```

- The player's own movements in one currency (default `CASH`), **newest first**.
- `amount` is signed: a credit is positive, a debit negative and a rejected debit `0`.
  `requestedAmount` is always the positive amount asked for.
- `balanceAfter` is this currency's balance after the request. For a rejected debit it is the
  unchanged balance, so the row shows that nothing moved. `rejectionCode` is set only for
  `DEBIT_REJECTED`.
- **Keyset pagination.** The order is `(occurred_at DESC, request_id DESC)`. `request_id` is
  unique, so the order is total, and rows with the same time are never lost or repeated across
  pages. `nextCursor` is an opaque string: base64url, without padding, of
  `<ISO-8601 instant>~<uuid>`. Pass it back as `before` to get the next, older page. It is `null`
  on the last page. `limit` is 1..100 and defaults to 50.
- A player without a wallet (yet) gets an empty page, not a 404.

**`GET /api/wallets/me/summary?from=<instant>&to=<instant>&currency=CASH`**

```json
{ "from": "2026-12-06T00:00:00Z", "to": "2026-12-13T00:00:00Z",
  "income": 1100000, "expenses": 2050000, "net": -950000,
  "byCategory": [ { "category": "flights", "income": 300000, "expenses": 50000, "net": 250000, "count": 4 },
                  "… every category, fixed order …" ] }
```

- The range is half-open, `[from, to)`. `to` defaults to now and `from` to seven days before
  `to`. At most 31 days.
- Only `CREDITED` and `DEBITED` rows count. `income` is the sum of the credits. `expenses` is the
  sum of the debits as a **positive** number. `net = income − expenses`. `count` is the number of
  movements that moved money.
- `byCategory` always lists all seven categories in the order of section 2, zeros included, so
  the shape is stable for charts.

**Errors.** Each is a `ProblemDetail` with `code`, through the existing `ApiExceptionHandler`
(`InvariantViolationException` → 400):

| Code | When |
|---|---|
| `wallet.invalid_limit` | `limit` not a whole number in 1..100 |
| `wallet.invalid_cursor` | `before` not made by the server |
| `wallet.invalid_range` | `from`/`to` not an ISO-8601 instant, or `from >= to` |
| `wallet.range_too_large` | `to − from` over 31 days |
| `wallet.invalid_currency` | `currency` not one of `CASH`, `CREDITS`, `PRESTIGE`, `RESEARCH_POINTS` |

Without a token the response is 401.

### 2. Categories (ours)

`CashFlowCategory.of(reason)` is one pure domain function. The history and the summary both use
it, and it is the only place a reason is interpreted. The wallet still moves money without
reading the reason.

| Category (`code`) | Reasons |
|---|---|
| `flights` | `flight.revenue`, `flight.loss` |
| `aircraft` | `aircraft.purchase`, `aircraft.sale` |
| `maintenance` | `aircraft.check_a`, `aircraft.check_d` |
| `network` | `route.open`, `hub.purchase` |
| `studies` | `route.audit`, `route.study` |
| `refunds` | `aircraft.refund`, `route.refund`, `hub.refund`, `audit.refund`, `study.refund`, and any other reason ending in `.refund` not listed in another row |
| `loans` (round 8, [ADR 0028](0028-research-upstream-unlocks-and-discounts.md)) | `loan.disbursement`, `loan.installment`, `loan.repayment`, `loan.refund` |
| `research` (round 8, [ADR 0028](0028-research-upstream-unlocks-and-discounts.md)) | `research.budget`, `research.purchase`, `research.refund`, `lab.convert` |
| `other` | everything else, including reasons this version does not know |

- An unknown reason is `other`, never an error.
- The mapping is stable: a published reason keeps its category, and codes never change.
- A new asker adds its reasons to the table in the same change.
- `maintenance` is a seventh category beyond the brief's six. Fleet already sends check payments,
  and the source's accounting counts maintenance as its own cost.

### 3. Persistence and transactions

- **JPA only.** Both queries are JPQL through the `EntityManager` on the existing
  `WalletRequestJpaEntity` (`WalletMovementHistoryAdapter`), so there is no native SQL.
  - The page query reads `limit + 1` rows, so it can tell whether there is a next page without a
    `COUNT`.
  - The keyset predicate is
    `occurredAt <= :t AND (occurredAt < :t OR requestId < :id)`. The first condition gives the
    index scan its range bound.
  - The summary groups by `(reason, outcome)` with `SUM`/`COUNT`, and Java folds the reasons into
    categories with the section 2 function, so the mapping is not repeated in SQL.
- **Index** `ix_wallet_request_history (player_id, currency, occurred_at DESC, request_id DESC)`
  in `V4__wallet_request_cashflow_index.sql`. The V2 index `(player_id, occurred_at)` stays.
- **No lock.** Each use case is one `@Transactional(readOnly = true)` method. `wallet_request`
  rows are written once and never updated, so a read sees only complete rows and writes nothing
  back. Entities are loaded read-only.
- There is no remote call, no in-memory state and no scheduled job, so ADR 0019 adds no inventory
  row.

### 4. Layout

| Layer | Types |
|---|---|
| `domain.cashflow` | `CashFlowCategory`, `MovementOutcome` (sign rules), `WalletMovement`, `HistoryCursor`, `CashFlowPeriod`, `ReasonTotal`, `CashFlowSummary` |
| `application.port.in` | `GetCashFlowHistoryQuery`, `CashFlowHistoryRequest`, `CashFlowHistoryPage`, `GetCashFlowSummaryQuery`, `CashFlowSummaryRequest` |
| `application.port.out` | `WalletMovementHistory` |
| `application.service` | `GetCashFlowHistoryService`, `GetCashFlowSummaryService` |
| `adapter.out.persistence` | `WalletMovementHistoryAdapter` |
| `adapter.in.web` | `CashFlowController`, `CashFlowHistoryResponse`, `CashFlowSummaryResponse` |

## Deferred

- **Grouping by game day.** The source groups movements by day, and flights in particular. The
  wallet has no game clock: World owns it, and the only copies are in fleet and operations.
  Converting `occurredAt` to a game day here would need a remote call or a new consumer of
  `GameWorldStarted`. When it is needed, the frontend can group by game day with the world clock
  it already has. Alternatively, a later ADR can add a game-day column at write time. Until then,
  `flight.revenue` / `flight.loss` are already one movement per settled game day (round 7 brief),
  so the flights are grouped where they are created.
- **Forecast screen.** It needs operations' schedule, demand and weekly charges, which come later.
- **Frontend page.** The next round. `docs/decisions/DONE-cashflow.md` lists the schema and query
  keys.
- **Totals per day for a chart.** These would be a third endpoint, or a `groupBy=day` on the
  summary, once a design asks for them.

## Consequences

- The cash-flow screen costs nothing on the write path, and it is only as complete as the
  `wallet_request` log. That log holds every request since V2, but not the starting balance
  (`WalletOpened` is not a request).
- The history shows a request's reason code as the asker wrote it. Display names belong to the
  frontend, keyed by `category` and `reason`.
- Adding a new asker means adding its reasons to `CashFlowCategory.KNOWN`. Until then its rows
  show under `other`.
