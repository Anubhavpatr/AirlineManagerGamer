# ADR 0030: Progression context (stars, daily ranking, characteristic points)

- Status: accepted
- Date: 2026-12-14
- Builds on: [ADR 0001](0001-pessimistic-locking.md) (pessimistic locking),
  [ADR 0017](0017-operations-context.md) (daily results, game clock replica),
  [ADR 0018](0018-outbox-relay-mini-transactions.md) and
  [ADR 0019](0019-database-coordination-and-job-leases.md) (job leases, `SKIP LOCKED` claims),
  [ADR 0026](0026-research-context.md) (`CHARACTERISTIC_POINTS` effects),
  [ADR 0033](0033-pact-contract-testing.md) (message pacts).
- Contract: `docs/next/round-9-brief.md` Part 2, section A (frozen).
- Decision log: `docs/decisions/agent-progression.md` (D17–D25, D29–D33).

Every rule is marked **(source)** when the source game describes it and **(ours)** when it is our
design.

## Context

**(source)** An airline earns stars from its seven-day average structural profit and loses them when
the average falls. A general ranking orders all airlines by that average, refreshed daily at
midnight, with a filter by three star categories. Characteristic values come partly from research.

Operations owns the daily result (ADR 0017) and, from round 9, its structural profit
([ADR 0031](0031-operations-banking-home-progression-upstream.md)). Nothing in the game ranks players
yet, and the research tree already grants `CHARACTERISTIC_POINTS` effects that nobody reads.

## Decision

A new service `progression-service` (package `com.airlinemanager.progression`, port 8089, schema
`progression`, topic `progression.standing.events.v1` keyed by `playerId`). It consumes
`operations.result.events.v1`, `world.world.events.v1`, `player.player.events.v1` and
`research.research.events.v1` (group `progression-service`, inbox + DLT as everywhere).

### Stars and the seven-day average (ours)

- The **structural profit** of a game day is Operations' `structuralProfit`; for a round 7/8 event
  without it, `profit`; for an unpaid event without `profit`, `−amount`.
- Aggregate `Standing(playerId)` keeps at most 14 game days. `recordDay` is idempotent per day: a
  newer event for a stored day replaces it only if it carries `structuralProfit` and the stored one
  did not; a day older than the 14-day window is ignored.
- **Seven-day average** ending at `X` = `floorDiv(Σ X−6..X, 7)`, a missing day counts 0, never stored.
- **Stars** = the highest level whose threshold is ≤ the current average (5,000; 20,000; 50,000;
  100,000; 200,000; 400,000; 750,000; 1,250,000; 2,000,000; 3,000,000 CASH a day,
  `app.progression.star-thresholds`); no hysteresis. **Tiers** `NONE` 0, `REGIONAL` 1–3,
  `CONTINENTAL` 4–6, `GLOBAL` 7–10.
- `StarsChanged` on the first recorded day (`previousStars` `null`) and on every level change.

### Daily ranking (ours)

- Job `progression.ranking` (lease, 30 s) claims the single `ranking_cursor` row with
  `FOR UPDATE SKIP LOCKED` and builds the snapshot of the day `D` that ended (the day before the
  current game day): every player with a stored day in `D−13..D`, by the average ending at `D`
  highest first; ties by more stars (of that average), earlier first stored day, `playerId`; dense
  positions. One mini transaction per day inserts the snapshot (PK `game_day` backstop) and its
  entries and advances the cursor. At most one older day is caught up per run; older missed days are
  skipped and logged by the job.
- Job `progression.rank-publish` (lease, 5 s) claims unpublished entries (`SKIP LOCKED LIMIT 25`) and
  writes one `RankRecorded` per entry (`previousPosition` `null` when unranked the day before).
- `GET /api/progression/ranking?tier=&page=` reads the newest snapshot, 50 per page; the display
  name comes from the `player_name` replica (`"Unknown airline"` until the player event arrives).
  `displayName` is the only data shown about another player.

### Characteristic points (ours)

- Each `ResearchCompleted` with `CHARACTERISTIC_POINTS` effects adds the sum of their values to the
  player's unallocated pool once: inbox by `eventId`, and `characteristic_grant` PK
  `(player_id, research_id)` so a research never pays twice.
- `POST /api/progression/characteristic-points { characteristic, points }` moves points to one of
  `VALUE_FOR_MONEY`, `COMFORT`, `RELIABILITY`, `ONBOARD_EXPERIENCE`, `EXTRAS` (not `SAFETY`), steps of
  10, at most 300 per characteristic, final. It publishes `CharacteristicPointsAllocated` with the
  characteristic's new total, which Operations replicates (ADR 0031).
- Errors: `progression.points_unavailable` 409, `progression.characteristic_cap` 409,
  `progression.invalid_points` 400, `progression.invalid_characteristic` 400,
  `progression.invalid_tier` 400, `progression.invalid_page` 400.

### Coordination (ADR 0019 rows added)

`Standing` and `CharacteristicPoints`: first insert under advisory xact locks
`progression.standing:<playerId>` / `progression.points:<playerId>`, then `PESSIMISTIC_WRITE`.
`player_name`: conditional upsert (newest `occurredAt` wins). Jobs as above. Three outbox aggregate
types (`Standing`, `Ranking`, `CharacteristicPoints`), all keyed by `playerId` on one topic.

### Contracts (ADR 0033)

Consumer pacts progression ← operations (settled and unpaid, with and without the round 9 fields),
world, player and research (with and without `CHARACTERISTIC_POINTS`); provider verification of its
three events for home-view and operations.

## Deferred

The airline value column; other sources of characteristic points (services research, staff); unlocks
by stars; star hysteresis; payroll, rent and taxes in the structural profit.

## Consequences

- A new service with the usual wiring (compose, gateway route `/api/progression/**`, CI image).
- The ranking is a daily snapshot: a player's position changes once a game day, after the job runs.
- A replica that falls behind more than one day skips the older snapshots instead of building them
  all (logged); positions of skipped days are never published.
