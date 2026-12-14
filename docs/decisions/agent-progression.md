# Agent log: progression (round 9, branch `feature/progression`)

Brief: [`docs/next/round-9-brief.md`](../next/round-9-brief.md) Part 2 (A, B1 to B6) and the pacts of
every new or changed contract of this round (Part 1, P-e). Standing rule: no questions to the user;
every choice below is the recommended or simplest one consistent with the brief and is recorded here.

## 1. Plan

### Aggregates and replicas

| Service | Aggregate / replica | Table | Lock |
|---|---|---|---|
| banking | `Loan` (changed: records `LoanTermsChanged`) | `loan` (unchanged) | player lock, then loan row `PESSIMISTIC_WRITE` (unchanged) |
| operations | `SpendingHistory` (per player; newest row decides) | `spending_level_history` (V3) | first row: advisory xact `operations.spending:<playerId>`; later: newest row `PESSIMISTIC_WRITE` |
| operations | `LoanCharge` replica (one per loan) | `loan_charge` (V4) | inbox PK, `INSERT … ON CONFLICT DO NOTHING`, then the row `PESSIMISTIC_WRITE` |
| operations | `characteristic_allocation` replica | `characteristic_allocation` (V4) | inbox PK, then one conditional upsert (`ON CONFLICT … DO UPDATE … WHERE total < EXCLUDED.total`): compare-and-set, no read-modify-write |
| operations | `DailyResult` (changed: `loanCharges` stored at settlement, `structuralProfit` derived) | `daily_result.loan_charges` (V4) | unchanged (cursor `SKIP LOCKED`, then the new row) |
| operations | `flown_aircraft.round_trip_minutes` (V3) | | unchanged (aircraft advisory lock, open segment row) |
| progression | `Standing` (per player, ≤ 14 days) | `standing`, `standing_day` | first insert: advisory xact `progression.standing:<playerId>`; then `standing` row `PESSIMISTIC_WRITE` |
| progression | `CharacteristicPoints` (pool + five allocated totals) | `characteristic_points`, `characteristic_grant` | first insert: advisory xact `progression.points:<playerId>`; then row `PESSIMISTIC_WRITE`; grant PK `(player_id, research_id)` |
| progression | `RankingSnapshot` (one per game day) | `ranking_snapshot`, `ranking_entry`, `ranking_cursor` | job lease, then `ranking_cursor` `FOR UPDATE SKIP LOCKED`; snapshot PK `game_day` backstop |
| progression | replicas `player_name`, `game_clock` | | `player_name`: advisory xact `progression.player:<playerId>` then row; `game_clock`: one row `PESSIMISTIC_WRITE` (as other services) |

### Lock orders (Javadoc of each class repeats them)

- `RecordDailyResultService` (progression): inbox PK → advisory `progression.standing:<playerId>` (only
  when the row is absent) → `standing` row `FOR UPDATE` → outbox insert.
- `GrantCharacteristicPointsService` / `AllocateCharacteristicPointsService`: inbox PK (grant only) →
  advisory `progression.points:<playerId>` (absent row only) → `characteristic_points` row `FOR UPDATE`
  → `characteristic_grant` insert (PK backstop) → outbox.
- `RankingService.buildNext`: `ranking_cursor` `FOR UPDATE SKIP LOCKED` → snapshot insert (PK
  backstop) → entries insert → cursor update. Standings are plain reads.
- `RankPublishService.publishBatch`: `ranking_entry` rows `FOR UPDATE SKIP LOCKED LIMIT 25` → outbox
  inserts → `published = true`.
- `ChangeSpendingLevelService` (operations): newest history row `FOR UPDATE` (or advisory
  `operations.spending:<playerId>` then re-read when none) → insert.
- `ReplicateLoanChargesService` (operations): inbox PK → `loan_charge` insert-if-absent → row `FOR UPDATE`.

### New jobs (ADR 0019 rows)

| Job (lease) | Interval | Claim |
|---|---|---|
| `progression.ranking` | 30 s (`app.progression.ranking-interval`) | `ranking_cursor` `FOR UPDATE SKIP LOCKED`, one day per mini transaction |
| `progression.rank-publish` | 5 s (`app.progression.rank-publish-interval`) | `ranking_entry` `published = false` `FOR UPDATE SKIP LOCKED LIMIT 25` |

## 2. Decisions

(Appended as work proceeds.)
### Banking (B2)

- **D1. `LoanTermsChanged` only when the weekly payment really changes.** `Loan.changeWeeklyPayment`
  records the event iff the new payment differs (a shortening by weeks that gives the same ceiling, or
  a repayment that leaves the payment equal, publishes nothing: Operations would change nothing).
- **D2. `PENALTY` is in the enum but not emitted.** The round 8 rules add a missed installment's 5 %
  penalty to `remaining` without recomputing `weeklyPayment` (the last installment absorbs it), so no
  weekly payment changes on a penalty. The reason value is kept in the frozen payload contract for the
  day a penalty recomputes the payment; recorded in ADR 0031.
- **D3. `Loan.shorten(weeks, now)`** (was `shorten(weeks)`): the event needs `changedAt`;
  `ShortenLoanService` now takes the `DomainEventPublisher` and the `Clock` and publishes through the outbox.
  `changedAt` = the real instant of the change (= the event's `occurredAt`).

### Operations (B1, B3 to B5)

- **D4. Characteristics are player-wide per game day** and computed from every segment of the player that
  overlaps the day (`DayCharacteristics`), with the fares valid at the start of the day (`faresOn`), the level in
  force that day and the allocation replica as stored at settlement time (the replica is not historised:
  allocations are final and only grow).
- **D5. Market view uses today's effects** (`TodayEffects` → `MarketViews`), so the route screen shows what the
  settlement will pay; studies (simulations, audits) stay neutral: a study prices the market, not the airline.
- **D6. Utilisation per aircraft sample** = per flown segment that flew that day (an aircraft rescheduled mid-day
  counts twice in the mean; rare and harmless).
- **D7. Extras** = `floor(passengers (both legs) × extrasPerPassenger)` added to the route's revenue;
  `extrasPerPassenger` = `4 × (v − 500) / 500` with 2 decimals rounded down; aircraft shares get their exact part.
- **D8. Bonus basis points** are rounded half up (`bonusBp`); API percentages = bp / 100 (exact, 2 decimals).
- **D9. `GET /characteristics`**: `spendingLevel` is the newest level chosen (it may apply from tomorrow, the
  control shows it); `values` and `bonuses.costPercent` use the level in force today; `spendingChangeableAt` is
  `null` when a change is allowed now. Before the game clock starts: `gameDay null`, values `500 + A`.
- **D10. `PUT /spending`** answers with the `GET` body read in a second (read-only) transaction after the change
  commits. Changing to the same level is allowed (and starts the cooldown).
- **D11. Spending first-row lock**: newest row `FOR UPDATE`; when none, advisory xact
  `operations.spending:<playerId>` then a second `FOR UPDATE` read (the second waiter sees the first's row).
- **D12. Allocation replica** is one conditional upsert (`… DO UPDATE … WHERE total < EXCLUDED.total`) instead
  of insert-then-lock: a compare-and-set is enough (ADR 0019 R1); unknown characteristics and `SAFETY` ignored.
- **D13. Loan replica**: an event for a loan with no row inserts the row it implies (`TermsChanged` → `ACTIVE`
  with its payment, `Repaid` → `CLOSED`, `Defaulted` → `DEFAULTED` with payment 0); a closed loan never changes.
- **D14. `structuralProfit` is derived** (`profit − loan_charges`), not stored; only `loan_charges` is stored.
- **D15. `DailyResultUnpaid.profit`** = `revenue − costs` of the day (round 7 meaning), not `−amount`.
- **D16. Operations declares the DLTs** of its two new consumed topics; the topics themselves are created by their
  producers (banking, progression), as for the existing consumed topics.

### Progression (A)

- **D17. Ranking stars** in a snapshot are the stars of the average ending at that day (what `RankRecorded`
  carries), not the player's current stars; with equal averages the stars tie-break is then always equal and
  the first-day and `playerId` tie-breaks decide.
- **D18. Catch-up**: the cursor's next day is `max(lastBuilt + 1, D − 1)` (`D` = the day that ended); one run of
  the job builds at most two snapshots (one mini transaction each); skipped days are logged by the job (the
  application service returns the count: no logging in the application layer, ArchUnit rule).
- **D19. An existing snapshot** for the due day (built by another replica) only advances the cursor.
- **D20. `players`** in `GET /ranking` counts the entries of the filter (paging); `me` is the caller's line of
  the whole snapshot (its overall position) whatever the filter; `RankRecorded.players` is the snapshot size.
- **D21. Unknown display name** (the player event has not arrived): `"Unknown airline"`; names are replicated with
  one conditional upsert (newest `occurredAt` wins) and cut to 100 characters.
- **D22. Allocation without a points row** answers `progression.points_unavailable` without inserting anything;
  only a research grant creates the row (advisory lock `progression.points:<playerId>`).
- **D23. Grant order**: inbox → `characteristic_grant` insert-if-absent → points row lock; a research without
  `CHARACTERISTIC_POINTS` (or with value 0 / null) is ignored in the listener (no inbox row needed).
- **D24. A malformed `page`** (not an integer) is `progression.invalid_page` 400, like a negative one.
- **D25. Outbox aggregate types** `Standing`, `Ranking`, `CharacteristicPoints`, all keyed by `playerId` on the
  one topic.

### Home (B6)

- **D26. `lastSevenDays`** keeps every stored day within the seven days ending at the newest day seen (missing
  days are absent, not zero); for one day the event that occurred last wins. An older day than the block's day
  now fills the strip, so its event is `APPLIED` (the block itself still ignores it); a day older than the strip is
  `STALE_EVENT`. Stored in `home_result_day`, written under the existing `home.operations:<playerId>` lock.
- **D27. Unpaid with round 9 fields**: `revenue`/`costs` shown when both are present; `profit` = the event's
  `profit`, else `−amount`.
- **D28. `standing`**: `StarsChanged` owns stars/tier/average/gameDay; a `RankRecorded` before any `StarsChanged`
  fills them from its own fields; `positions` = the last seven snapshot days. Lock `home.standing:<playerId>`.

### Pacts (after merging `feature/pact-foundation`)

- **D29. Variant names.** The new operations variants are `"operations.DailyResultSettled v1: loan charges"` and
  `"operations.DailyResultUnpaid v1: day figures"`; the plain `v1` interactions stay as the "without" side (a
  round 7/8 producer). The provider always sends the additive fields; the "without" pacts just don't read them.
- **D30. research-service provider** gains two `@PactVerifyProvider` methods (`characteristic points`,
  `no characteristic points`): the progression ← research pair cannot be verified otherwise. Only that test file
  of research-service is touched (`contract/pact`, a new contract of this round).
- **D31. The merged operations provider test** used the round 7 `DailyResultUnpaid` constructor, which B1
  replaced; it now passes the round 9 fields (`profit = −amount`, no loan charges).
- **D32. `previousStars` / `previousPosition`** get a `nullValue` interaction although Home does not read
  them: the round 9 brief lists these variants explicitly (stricter than the README's nullable rule).
- **D33. Line endings.** On Windows pact-jvm writes CRLF; git normalizes to LF, so the second
  `pactConsumerTests` run shows no content change (`git diff --ignore-cr-at-eol` empty).
