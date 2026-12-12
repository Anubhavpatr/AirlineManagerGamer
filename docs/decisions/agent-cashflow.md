# Decision log: Agent 4, wallet cash flow (round 7)

Branch `feature/wallet-cashflow`. ADR: [0025](../adr/0025-wallet-cash-flow.md). Every question was
answered with the recommended option, without asking.

## Plan

The player's cash-flow history is a **read-only view of `wallet_request`**, the table where the
wallet already stores every credit and debit it answered (ADR 0006): request id, outcome,
currency, amount, reason, the balances after the request, rejection code and time. So this work
adds no event, no topic, no change to the credit/debit flow and no new table. It adds:

- **Domain (pure):**
  - `CashFlowCategory`: the one function from reason to category.
  - `MovementOutcome`: the sign rules.
  - `WalletMovement`: one history row.
  - `HistoryCursor`: the keyset cursor and its opaque encoding.
  - `CashFlowPeriod`: the summary range rules.
  - `CashFlowSummary`: the arithmetic over the totals per reason and outcome.
- **Application:**
  - Two query ports in `application.port.in`: `GetCashFlowHistoryQuery` and
    `GetCashFlowSummaryQuery`.
  - One read port in `application.port.out`: `WalletMovementHistory`.
  - Two services, each with one `@Transactional(readOnly = true)` method.
- **Adapters:**
  - `WalletMovementHistoryAdapter` in `adapter.out.persistence`: JPQL through the
    `EntityManager` on the existing `WalletRequestJpaEntity`.
  - `CashFlowController` in `adapter.in.web`, with its response records.
- **Migration:** `V4__wallet_request_cashflow_index.sql`, one index for the keyset query. V3 is
  the outbox relay state migration on this branch, so V4 is free.

## Decisions

| # | Question | Options | Chosen | Why |
|---|---|---|---|---|
| D1 | URL prefix | (a) `/api/wallets/me/...` (**Recommended**); (b) `/api/wallet/me/...` as the brief writes it | (a) | The gateway forwards `/api/wallets/**` (`ProxyController`, `WebClientConfig`), not `/api/wallet/**`, and `GET /api/wallets/me` already exists. With (b) the endpoints would be unreachable through the gateway, and I may not touch the gateway. **Deviation from the brief**, also listed in the DONE file. |
| D2 | Where the reason → category function lives | (a) domain enum `CashFlowCategory.of(reason)` (**Recommended**); (b) the web adapter; (c) SQL `CASE` | (a) | It is pure, unit tested in one place, and the history and the summary use the same function. In SQL it would be duplicated and could drift. |
| D3 | Category set and codes | (a) the brief's six, plus `maintenance` for `aircraft.check_a` / `aircraft.check_d` (**Recommended**); (b) only the brief's six, with checks under `aircraft` or `other` | (a) | Fleet already sends check payments (`RequestPurpose`), and the source's accounting lists maintenance as its own cost line (feature-inventory #12, #13). Putting them under "aircraft purchases" would mislabel them, and under "other" would hide a known cost. Codes: `aircraft`, `maintenance`, `network`, `studies`, `flights`, `refunds`, `other`. |
| D4 | Mapping rule | (a) an exact table of known reasons, plus any reason ending in `.refund` goes to `refunds`, and everything else to `other` (**Recommended**); (b) prefix rules (`aircraft.*`, `route.*`) | (a) | Prefixes would mis-file `route.audit` (a study) under network and `aircraft.refund` under aircraft. Every asker already names its refunds `<x>.refund`. An unknown reason is `other`, never an error. |
| D5 | Signed amount | credit `+amount`, debit `-amount`, rejected `0`; `requestedAmount` is always the positive amount asked | as the brief | A rejected debit moved nothing. The player still sees what was asked and the rejection code. |
| D6 | `balanceAfter` | the history currency's entry in the stored `balances` map | – | For a rejected debit this is the unchanged balance, so "no balance change" can be seen in the data. |
| D7 | Ordering and cursor | newest first by `(occurred_at DESC, request_id DESC)`; the cursor is base64url of `<ISO instant>~<uuid>`, opaque to clients | – | `request_id` is unique, so the order is total and equal `occurred_at` values cannot lose or repeat rows across pages. ISO-8601 keeps the microseconds Postgres stores. Anything that does not decode is `400 wallet.invalid_cursor`. |
| D8 | Keyset predicate | (a) `occurred_at <= :t AND (occurred_at < :t OR request_id < :id)` in JPQL (**Recommended**); (b) a row-value comparison `(occurred_at, request_id) < (:t, :id)` | (a) | Plain JPQL, portable, no dependency on HQL tuple support. The extra `<=` gives Postgres a range bound on the index. |
| D9 | Index | (a) new `ix_wallet_request_history (player_id, currency, occurred_at DESC, request_id DESC)` in V4, and keep the V2 index (**Recommended**); (b) no index; (c) replace the V2 index | (a) | The V2 index `(player_id, occurred_at)` lacks the currency and the tie-breaker, so a page would need a sort. Dropping the V2 index is a contract step that no one asked for, and it costs little to keep. Plain `CREATE INDEX` (Flyway runs in a transaction, so not `CONCURRENTLY`). The table is small this round. |
| D10 | Limit | default 50, valid 1..100, anything else (including non-numeric) is `400 wallet.invalid_limit` | as the brief | – |
| D11 | Page size detection | fetch `limit + 1` rows; `nextCursor` is the last returned row's cursor only when there was an extra row | – | No `COUNT`, and the last page has `nextCursor: null`. |
| D12 | Currency parameter | default `CASH`; any `Currency` name; unknown is `400 wallet.invalid_currency` | – | The brief says other currencies can be selected by a parameter. A code of our own keeps the error in the `ProblemDetail` style. |
| D13 | Summary range | `from` inclusive, `to` exclusive. Defaults: `to` = now, `from` = `to − 7 days`. `from >= to` or an unparsable instant is `400 wallet.invalid_range`. More than 31 days is `400 wallet.range_too_large` | (Recommended) | Half-open ranges can be laid side by side without counting a row twice. Seven days matches the source's 7-day accounting window. |
| D14 | Summary arithmetic | `income` = sum of `CREDITED`, `expenses` = sum of `DEBITED` as a **positive** magnitude, `net = income − expenses`; per category the same plus `count` (credited + debited rows). Uses `Math.addExact` | (Recommended) | `DEBIT_REJECTED` is not counted, as the brief says. Positive expenses read naturally ("expenses 1,200,000"), and `net` carries the sign. |
| D15 | `byCategory` shape | every category, always, in a fixed order (`flights, aircraft, maintenance, network, studies, refunds, other`), zeros included | (Recommended) | Stable for charts and tests. The frontend can hide zero rows. |
| D16 | Summary query | JPQL `GROUP BY reason, outcome` with `SUM` and `COUNT`, then the categories are folded in Java with the D2 function | – | JPQL can express it, so no native query is needed (ARCHITECTURE.md §9). Grouping by category in SQL would duplicate D2. |
| D17 | Player without a wallet yet | (a) empty page and zero summary (**Recommended**); (b) 404 `wallet.not_found` | (a) | No rows means no movements. A 404 would need a second query and would make the history screen flicker right after registration. `GET /api/wallets/me` keeps its 404. |
| D18 | Locks and transactions | `@Transactional(readOnly = true)`, no lock | – | `wallet_request` rows are written once and never updated (V2), so a read cannot see a half-done change, and nothing is written back. There is no remote call, no in-memory state and no scheduled job. |
| D19 | Errors | `InvariantViolationException` with codes `wallet.invalid_cursor`, `wallet.invalid_limit`, `wallet.invalid_range`, `wallet.range_too_large`, `wallet.invalid_currency`; the existing `ApiExceptionHandler` maps them to 400 | – | No handler change is needed: `InvariantViolationException` is already 400 with `code`. |
| D20 | Foreign players | the controller has no player parameter. The id comes only from the JWT `sub` | – | Another player's data is impossible by construction. A web test sends `?playerId=` and `/api/wallets/{otherId}/transactions` and checks that both are ignored or 404. |
| D21 | Test doubles in the web test | a hand-written recording fake registered as a `@TestConfiguration` bean (**Recommended**, the brief asks for a fake); (b) `@MockBean` | (a) | The fake records the arguments, so the test can check that the player came from the token. |
| D22 | Game-day grouping, forecast, frontend page | deferred | – | The wallet has no game clock (World owns it), the forecast needs operations, and the frontend is another agent's next round. See the ADR. |
