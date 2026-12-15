# Decisions log: cargo agent (round 13, branch `feature/cargo`)

Contract: `docs/next/round-13-brief.md`, Part 1. Design record: `docs/adr/0044-cargo-context.md`.

## Plan

**Aggregates.** `CargoMarket` (one per route: terms, rate history, cooldown; tables `cargo_route` and
`cargo_rate_history`), `CargoServices` (one per player: six settings with their history; `cargo_services` and
`cargo_service_setting`), `CargoDay` (one per player and game day: the result and its one wallet request; `cargo_day`).
Work row: `cargo_cursor`. Replicas: `cargo_route` (the market's own row), `freighter_segment`, `cargo_unlock`,
`game_clock`.

**Day and cursor model of `cargo.settlement`.**

- The cursor is created by the `CARGO_UNLOCKED` event, so it exists exactly for the players who may use cargo and
  "nothing is settled before the unlock" needs no extra check. `next_game_day` starts at the game day of the event.
- A day is due once it is complete (`next_game_day <= today - 1`).
- The job always settles yesterday: a cursor further behind jumps to it, and the days in between get no row.
- One mini transaction per player and day: cursor, new `cargo_day` row, outbox row.

**Lock orders (ADR 0019 rows).**

| Site | Lock | Order |
|---|---|---|
| `RouteOpened` / `RouteClosed` | `cargo_route` insert `ON CONFLICT DO NOTHING`, else the row `PESSIMISTIC_WRITE` | inbox, then the row |
| Freighter assigned / unassigned | advisory xact `cargo.aircraft:<aircraftId>`, then its open segment `PESSIMISTIC_WRITE` | inbox, advisory, row |
| Unlocks | `cargo_unlock` and `cargo_cursor` inserts `ON CONFLICT DO NOTHING` | inbox, unlocks, cursor |
| Rate change | `cargo_route` row `PESSIMISTIC_WRITE` | one lock |
| Setting change | `cargo_services` row `PESSIMISTIC_WRITE`; the first one under advisory xact `cargo.services:<playerId>` | row, else advisory then row |
| Settlement claim | `cargo_cursor` `FOR UPDATE SKIP LOCKED`, at most 25, at most 40 batches a run | lease `cargo.settlement` first |
| Settlement of one day | the player's `cargo_cursor` row `FOR UPDATE SKIP LOCKED`, then the new `cargo_day` row | cursor, day |
| Wallet answer | `cargo_day` row `PESSIMISTIC_WRITE` | one lock |
| Game clock | advisory xact `cargo.game_clock:main` | inbox, advisory |

## Decisions

| # | Question | Chosen | Why |
|---|---|---|---|
| 1 | The prompt says ten cargo services, the frozen table C-c has six | Six | The brief is the frozen contract; ten is the source's count, and C-e, U-a and the web states all use the six |
| 2 | `cargo_route` and `CargoMarket`: one row or two | One: the replica row is the market's row | The brief creates the market with the route; operations' `route_market` does the same |
| 3 | When the cursor is created | On `CARGO_UNLOCKED`, not on the first route | See the plan |
| 4 | A player two complete days behind | Only yesterday is settled | "A player more than one day behind skips to yesterday" |
| 5 | Putting the current value again (rate or setting) | 200, nothing stored, no cooldown started | The cooldown limits changes, and nothing changed |
| 6 | Order of the checks on writes | `not_unlocked` first, then not found, then range or setting, lock, cooldown | "Every write endpoint answers `cargo.not_unlocked`" until the unlock |
| 7 | A closed route on `PUT …/rate` | `cargo.route_not_found` 404 | C-e has no "closed" code |
| 8 | `capacityPerDay` in `GET /api/cargo` | Tonnes per direction that today's weekday offers with the freighters assigned now | Same unit as `demandPerDay`; a freighter assigned this afternoon already shows its full day |
| 9 | Characteristics and penalty in both GETs | Those in force today; a pending change shows as `nextSetting` | As operations' services totals |
| 10 | A freighter assignment without `departures` | Not processable: dead-letter topic | Fleet has sent `departures` since round 6, freighters exist since round 13 |
| 11 | Wallet request id | Real version 5 (SHA-1) in cargo's own namespace | As operations; the brief asks for v5 |
| 12 | A flown route whose `RouteOpened` has not arrived when the day is settled | It earns and costs nothing; the job logs a warning | The two topics have no common order; the day is not settled again |
| 13 | Cooldowns as settings or constants | Constants (`CargoMarket.RATE_COOLDOWN`, `CargoServices.CHANGE_COOLDOWN`) | The brief fixes P1D, and a shorter one would put two changes on one effective day |
| 14 | `GET /results?days=` | The newest `days` rows, as operations' results | Skipped days have no row, so a window of days could look empty |
| 15 | CI's health wait (`seq 8080 8092` in `ci.yml`) and `CARGO_SETTLEMENT_INTERVAL` for e2e | Not changed, left to the integrator | The brief allows this agent the image matrix only |
| 16 | `CashFlowSummaryTest` failed after merging the upstream branch (it lists every category, `CARGO` is new) | Added the missing row here | One test line; `./gradlew build` could not pass without it. Both sides add the same line if the upstream agent fixes it too |
