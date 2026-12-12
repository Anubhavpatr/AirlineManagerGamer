# Agent 1 (research-service), round 8: decision log

Branch `feature/research-service`. Contract: `docs/next/round-8-research-loans-brief.md` section A.
Standing rule: no questions to the user; every choice is the recommended one and written here.

## 1. Plan

### Aggregates

| Aggregate | Tables | What it guards |
|---|---|---|
| `PlayerResearch` (root `player_research`) | `player_research`, children `research_progress` (one row per item that is `PAYMENT_PENDING`, `IN_PROGRESS` or `DONE`; `LOCKED` and `AVAILABLE` are derived, never stored) and `research_payment` (one row per R$ debit asked for a research, with its outcome and refund) | one active research per player, prerequisites, the purchase saga, completion and its effects |
| `LabConversion` (`lab_conversion`) | one row per conversion | the Lab saga: debit R$, then credit CASH; one live conversion per player and game day |
| work rows, not aggregates | `research_cursor` (daily budget), `game_clock` (World's clock settings) | the budget job's progress; game days |
| reference data | `research_item`, `research_prerequisite` (seeded in V1) | the tree, read-only |

The tree is **data** (V1 seed) evaluated by one domain rule set (`ResearchTree`): an item is
`AVAILABLE` when every listed prerequisite is `DONE` and, if it has a general requirement
`{level, count}`, at least `count` non-bonus GENERAL items of that level are `DONE`. The brief's rules
become data: level n+1 items carry `{n, 3}`; chains list the previous level of the same kind; a
bonus lists every other item of its level; aircraft list the previous model of their branch and carry
`{2|3|4, 1}` by runway category. A unit test parses V1 and compares it with the brief's tree built in
Java, so the seed cannot drift from the brief.

### Lock order per use case

| Use case | Locks, in order |
|---|---|
| `PlayerCreated` (open profile) | inbox insert → advisory xact `research.cursor:<playerId>` → insert `player_research` if absent → insert `research_cursor` if absent (PK backstops) |
| start research (`POST …/start`) | (profile missing only: advisory `research.cursor:<playerId>` + inserts as above) → `player_research` `PESSIMISTIC_WRITE` (children loaded under it) → outbox |
| wallet answer, research | inbox → plain lookup of the player by `research_payment.request_id` → `player_research` `PESSIMISTIC_WRITE` → re-find the payment in the locked aggregate → outbox |
| wallet answer, Lab | inbox → `lab_conversion` `PESSIMISTIC_WRITE` by debit or credit request id → outbox |
| Lab conversion request | advisory xact `research.lab:<playerId>` → plain read of `player_research` (lab level) → check no live conversion that game day → insert (partial unique index `(player_id, game_day) WHERE status <> 'CANCELLED'` backstop) → outbox |
| `research.budget` job | claim `research_cursor` `FOR UPDATE SKIP LOCKED` ≤ 25 (short tx) → per player and day: cursor `FOR UPDATE SKIP LOCKED` → plain read of the lab level → outbox → cursor update |
| `research.completion` job | claim `player_research` rows with a due `IN_PROGRESS` child `FOR UPDATE OF p SKIP LOCKED` ≤ 25 (short tx) → per player: `player_research` `FOR UPDATE SKIP LOCKED` → domain re-check → outbox |
| `research.payment-timeout` job | as completion with overdue `PAYMENT_PENDING` children; Lab: claim `lab_conversion` ids `SKIP LOCKED` ≤ 25 → per row `FOR UPDATE SKIP LOCKED` → domain re-check |
| `GameWorldStarted` | inbox → advisory `research.game_clock:main` → upsert unless stale |

No use case takes two row locks; the advisory lock always comes before the row lock.

### Lock sites for the ADR 0019 inventory

`PlayerResearchPersistenceAdapter.lockForCreation` (advisory `research.cursor:<playerId>`),
`PlayerResearchSpringDataRepository.findForUpdate` / `findForUpdateSkipLocked` /
`claimCompletionDueSkipLocked` / `claimPaymentOverdueSkipLocked`,
`ResearchCursorSpringDataRepository.claimDueSkipLocked` / `findForUpdateSkipLocked`,
`LabConversionPersistenceAdapter.lockForCreation` (advisory `research.lab:<playerId>`),
`LabConversionSpringDataRepository.findByRequestIdForUpdate` / `claimOverdueSkipLocked` /
`findForUpdateSkipLocked`, `GameClockPersistenceAdapter.lockForProjection`
(advisory `research.game_clock:main`), `JobLeases.tryAcquire` for the three leases.

## 2. Decisions

1. **Purchase request id per attempt (contract deviation, small).** The wallet de-duplicates by
   `requestId` and *replays the stored answer* (`DebitWalletService`): with the brief's
   `research:<playerId>:<researchId>` a player whose first debit was rejected would get the same
   rejection forever. The first attempt keeps the brief's name exactly; attempt `k ≥ 2` uses
   `research:<playerId>:<researchId>:<k>`. Refunds: `research:<playerId>:<researchId>:<k>:refund`.
   Every payment row is kept, so a late answer to an older attempt is still refunded.
2. **Free researches (bonus, cost 0).** The wallet refuses amounts ≤ 0, so no debit is sent: start
   goes straight to `IN_PROGRESS`, publishes `ResearchStarted`, and the `202` answer has
   `status: "IN_PROGRESS"` and `requestId: null`. Bonus duration: 1 min at every level (the brief
   only gives "1 min" for level 1 and "free" for the others).
3. **Item `level` of aircraft researches** = the general level their runway category requires
   (categories 5–7 → 1, 8 → 2, 9 → 3, 10 → 4).
4. **Additive API fields** (allowed by the contract rules): each item has `requiresGeneral:
   {level, count} | null` (the level rule that `prerequisites: [id]` cannot express), and `totals`
   has `characteristicPoints`. Item detail adds `startedAt`, `completesAt` as the brief says.
5. **Budget cursor with no clock.** `research_cursor.last_credited_game_day` is nullable: null = never
   credited; the first credit is the current game day when the job first sees the player (the
   creation day when the clock runs). Without the game clock no day is credited (instead of
   crediting from 1970).
6. **Budget days** are credited up to and including the current game day (a day's budget is
   available during that day); catch-up keeps the 7 most recent days, older ones are skipped (WARN).
7. **Lazy profile.** `POST …/start` and `POST lab/conversions` open the profile (and cursor) under the
   same advisory lock when `PlayerCreated` has not arrived yet; `GET` shows a fresh profile without
   writing.
8. **Lab statuses:** `PAYMENT_PENDING → CREDIT_PENDING → COMPLETED`, or `CANCELLED`. `cash` is the
   expected amount until `COMPLETED`. A cancelled conversion does not count toward the one-per-day
   limit. A late R$ debit after a cancellation is refunded with reason `research.refund` (same as
   research), request id v5 of `lab:<conversionId>:refund`.
9. **Lab rate hash:** FNV-1a 64-bit of the UTF-8 string `lab:<ISO game day>` (offset
   `0xcbf29ce484222325`, prime `0x100000001b3`, the same function as `AdvisoryLocks.key`),
   `Long.remainderUnsigned(hash, 501)`; the rate is fixed on the conversion when it is requested.
10. **Durations in CI:** `app.research.duration-divisor` (default 1) divides every duration (never
    below 1 s), so CI's e2e can run a research in seconds (`RESEARCH_DURATION_DIVISOR`).
11. **Wallet answers** handled: `WalletDebited` / `WalletDebitRejected` for research purchases and
    Lab debits, `WalletCredited` for Lab CASH credits; budget and refund credits are not tracked
    (a credit is never refused), so their answers count as unknown requests and are ignored.
12. **Gateway:** routing lives in Java (`GatewayProperties`, `WebClientConfig`, `ProxyController`) as
    well as the ymls; I add one research line to each, nothing else.
