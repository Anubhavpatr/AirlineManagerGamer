# DONE: wallet cash flow (round 7, Agent 4)

Branch `feature/wallet-cashflow`, not pushed. ADR: `docs/adr/0025-wallet-cash-flow.md`.
Decisions: `docs/decisions/agent-cashflow.md` (D1 to D22).

**Not verified locally** against Postgres or Kafka: no Docker was run, as instructed. The
Testcontainers suite (`CashFlowIntegrationTest`) is written and compiles, and CI has to run it.
The fast check passes: `./gradlew :services:wallet-service:build` gives 154 tests (unit, web
slice, ArchUnit and the ADR 0019 rule tests), 0 failures.

## What was built

The feature is read-only, over data the wallet already stores in `wallet_request`. There is no
new event, topic or table, and no change to the credit/debit flow. Only `services/wallet-service/**`
and docs changed.

- **Domain** (`domain.cashflow`, pure Java):
  - `CashFlowCategory.of(reason)` is the one reason → category function. It has seven categories:
    `flights`, `aircraft`, `maintenance`, `network`, `studies`, `refunds`, `other`. An unknown
    reason is `other`.
  - `MovementOutcome` holds the sign rules: credit +, debit −, rejected 0.
  - `WalletMovement` is one history row.
  - `HistoryCursor` is the keyset cursor: base64url of `<instant>~<uuid>`.
  - `CashFlowPeriod` is `[from, to)`: 7-day default, at most 31 days.
  - `ReasonTotal` and `CashFlowSummary` hold the exact summary arithmetic.
- **Application:**
  - In ports: `GetCashFlowHistoryQuery` and `GetCashFlowSummaryQuery`, with their request and page
    records.
  - Out port: `WalletMovementHistory`.
  - `GetCashFlowHistoryService` reads `limit + 1` rows, so it needs no `COUNT`.
    `GetCashFlowSummaryService` resolves the period with the `Clock`.
  - Both are `@Transactional(readOnly = true)` and take no lock.
- **Persistence:**
  - `WalletMovementHistoryAdapter` runs JPQL through the `EntityManager` on the existing
    `WalletRequestJpaEntity`, with no native SQL and read-only entities.
  - `V4__wallet_request_cashflow_index.sql` adds
    `ix_wallet_request_history (player_id, currency, occurred_at DESC, request_id DESC)`. The V2
    index stays.
- **Web** (`CashFlowController`; the player comes only from the JWT `sub`):
  - `GET /api/wallets/me/transactions?currency=CASH&limit=50&before=<cursor>` returns
    `{ items: [{ requestId, occurredAt, outcome, amount, requestedAmount, reason, category, balanceAfter, rejectionCode }], nextCursor }`.
  - `GET /api/wallets/me/summary?from=&to=&currency=CASH` returns
    `{ from, to, income, expenses, net, byCategory: [{ category, income, expenses, net, count }] }`.
  - Errors are 400 with codes `wallet.invalid_limit`, `wallet.invalid_cursor`,
    `wallet.invalid_range`, `wallet.range_too_large` and `wallet.invalid_currency`, through the
    unchanged `ApiExceptionHandler`.
- **Wiring:** two beans in `UseCaseConfig`.
- **Tests:**
  - Unit tests: every known reason, unknown ones, cursor round trip and garbage, sign rules,
    period bounds, summary arithmetic and overflow.
  - Application tests: keyset paging with equal times over an in-memory fake, the `limit + 1`
    rule, the summary period.
  - Web slice with recording fakes: status codes, error codes, 401, a foreign player cannot be
    addressed, read-only.
  - Testcontainers (CI only):
    - 1,000 rows in 20 groups of 50 equal times, paged by 37 and by 100. Nothing is lost or
      repeated, and the order equals the database's `ORDER BY`. Another currency and another
      player are excluded.
    - The summary equals the sum of the items.
    - A real rejected debit has `amount 0`, its code and an unchanged `balanceAfter`.
    - A player without a wallet gets an empty page.
    - The index exists.

## Deviations from the brief

1. **URL prefix `/api/wallets/me/...`, not `/api/wallet/me/...`** (D1). The brief says the gateway
   forwards `/api/wallet/**`. It forwards `/api/wallets/**` (`ProxyController`,
   `WebClientConfig`), and `GET /api/wallets/me` already lives there. With the brief's path the
   endpoints would be unreachable through the gateway, and I may not touch the gateway. Same
   shapes, different prefix.
2. **A seventh category, `maintenance`** (D3), for `aircraft.check_a` / `aircraft.check_d`. The
   brief lists six, but fleet already sends check payments, and they are neither purchases nor
   "other".
3. **One extra error code, `wallet.invalid_currency`** (D12), for an unknown `currency` parameter.
   It is a 400 like the others.
4. **No wallet means an empty history, not 404** (D17).

## ARCHITECTURE.md rows for the integrator

Replace the Wallet row of the section 3 context table with:

```
| Wallet / Economy | `wallet-service` | Core | `Wallet`; read model: cash-flow history and summary over the `wallet_request` log ([ADR 0025](docs/adr/0025-wallet-cash-flow.md)) | `WalletOpened`, `WalletCredited`, `WalletDebited`, `WalletDebitRejected` | `PlayerCreated`; commands `DebitRequested`, `CreditRequested` on its own topic ([ADR 0006](docs/adr/0006-wallet-credit-debit.md)) |
```

In section 7, replace the sentence "There is no HTTP endpoint that moves money." with:

```
There is no HTTP endpoint that moves money. The player reads their own movements, read-only, at
`GET /api/wallets/me/transactions` (keyset pages, newest first) and `GET /api/wallets/me/summary`
(income and expenses per category over at most 31 days), both over `wallet_request`
([ADR 0025](docs/adr/0025-wallet-cash-flow.md)). Every new wallet `reason` must be added to
`CashFlowCategory` in wallet-service, or it shows under `other`.
```

Add to the section 14 roadmap, after the `7` row:

```
| 7c | Wallet cash flow: history of the player's money movements (keyset pages, categories) and a period summary, read-only over `wallet_request` ([ADR 0025](docs/adr/0025-wallet-cash-flow.md)); game-day grouping, forecast and frontend page deferred | done (wallet fast checks green; `CashFlowIntegrationTest` pending in CI) |
```

No event catalogue, topic or consumer row changes. No ADR 0019 inventory row is needed: the
feature takes no lock and runs no job.

**Note for the round-7 operations agent / integrator:** the reasons `flight.revenue`,
`flight.loss`, `route.study` and `study.refund` are already mapped. A new reason needs a line in
`CashFlowCategory.KNOWN`, plus its test row in `CashFlowCategoryTest`.

## What needs CI

- `./gradlew :services:wallet-service:integrationTest`: the new `CashFlowIntegrationTest`, plus
  the existing `WalletServiceIntegrationTest`, which now also runs Flyway V4.
- Two things are checked only there:
  - Hibernate accepting `requestId < :cursorId` on a UUID in JPQL (Hibernate 6.5 supports
    ordering comparisons on `UUID`).
  - That Postgres's uuid order matches the paging. The test compares against the database's own
    `ORDER BY`.

## Frontend follow-up (next round)

These go in the wallet feature, `frontend/web/src/features/wallet/`, mirroring `homeKeys` and
`fleetKeys`.

```ts
// model/queryKeys.ts
export const walletKeys = {
  all: ["wallet"] as const,
  transactions: (currency: Currency) => ["wallet", "transactions", currency] as const, // useInfiniteQuery, pageParam = before
  summary: (currency: Currency, from: string | null, to: string | null) =>
    ["wallet", "summary", currency, from, to] as const
};
```

```ts
// api/walletSchemas.ts (zod)
export const currencySchema = z.enum(["CASH", "CREDITS", "PRESTIGE", "RESEARCH_POINTS"]);
export const cashFlowCategorySchema = z.enum([
  "flights", "aircraft", "maintenance", "network", "studies", "refunds", "other"
]);
export const walletMovementSchema = z.object({
  requestId: z.string().uuid(),
  occurredAt: z.string(),                                   // ISO-8601 instant, microseconds
  outcome: z.enum(["CREDITED", "DEBITED", "DEBIT_REJECTED"]),
  amount: z.number().int(),                                 // signed; 0 when rejected
  requestedAmount: z.number().int().positive(),
  reason: z.string(),                                       // raw code, e.g. "route.open"
  category: cashFlowCategorySchema.catch("other"),          // tolerate a future category
  balanceAfter: z.number().int().nonnegative(),
  rejectionCode: z.string().nullable()
});
export const transactionsPageSchema = z.object({
  items: z.array(walletMovementSchema),
  nextCursor: z.string().nullable()                         // opaque; pass back as ?before=
});
export const cashFlowSummarySchema = z.object({
  from: z.string(),
  to: z.string(),
  income: z.number().int(),
  expenses: z.number().int(),                               // positive magnitude
  net: z.number().int(),
  byCategory: z.array(z.object({
    category: cashFlowCategorySchema.catch("other"),
    income: z.number().int(),
    expenses: z.number().int(),
    net: z.number().int(),
    count: z.number().int()
  }))                                                       // all seven, fixed order, zeros included
});
```

- **Endpoints.**
  - `GET /api/wallets/me/transactions?currency=&limit=&before=`. `getNextPageParam` is
    `page.nextCursor ?? undefined`.
  - `GET /api/wallets/me/summary?from=&to=&currency=`. Omitting both gives the last 7 days.
    `to − from` must be at most 31 days.
- **Invalidation.** Invalidate `walletKeys.all` wherever `homeKeys.all` is invalidated after a
  write that moves money: buying or selling an aircraft, a check, opening a route, buying a hub,
  an audit, and from round 7 a study.
- **Error codes for `messages.ts`:** `wallet.invalid_limit`, `wallet.invalid_cursor`,
  `wallet.invalid_range`, `wallet.range_too_large`, `wallet.invalid_currency`.
- **Display.**
  - Show a rejected row greyed out, with `requestedAmount` and the rejection message, and no
    balance change.
  - Display names per `category` and per `reason` belong to the frontend.
  - Grouping by game day happens client-side with the world clock (ADR 0025, "Deferred").
