# Decision log: cargo upstream agent (round 13, Part 2)

Branch `feature/cargo-upstream`, base `fb9c140`. Contract: `docs/next/round-13-brief.md` PART 2 (U-a to U-g, frozen).
Standing rule: every open question is answered yes / with the recommended option and logged here.

## Plan

Migrations (no wallet migration):

| Service | Migration | Content |
|---|---|---|
| research | `V3__cargo_track_and_staff_perks.sql` | track `CARGO`, kind `STAFF`, `second_effect_ref`, 9 `CRG-*` and 3 `GEN-STAFF-*` rows |
| fleet | `V9__freighters.sql` | `cargo_tonnes` on `aircraft_model` and `aircraft` (default 0), cabin XOR cargo CHECKs, 3 freighter models |
| operations | `V8__cargo_demand_penalty.sql` | `cargo_demand_penalty_history` |
| staff | `V3__research_perks.sql` | `research_perk` |

Lock orders (ADR 0019 rows):

| Use case | Order |
|---|---|
| operations `ReplicateDemandPenaltyService` | inbox PK, then the player's penalty row of the effective day (`ON CONFLICT DO NOTHING`, else `PESSIMISTIC_WRITE`) |
| staff `RecordResearchPerksService` (mini tx 1) | inbox PK, then the player's `research_perk` row (`ON CONFLICT DO NOTHING`, else `PESSIMISTIC_WRITE`) |
| staff `ApplyResearchPerksService` (mini tx 2) | the workforce row `PESSIMISTIC_WRITE`, then a plain read of `research_perk` |
| staff hiring, training, retirement, assets, wallet answers | unchanged (workforce row); `research_perk` is a plain read taken after that lock |

## Decisions

- **D1** A `CRG-SVC-*` item carries two `CARGO_SERVICE_UNLOCK` effects, but `research_item` has one effect. V3 adds
  the nullable `second_effect_ref` (same kind as the first); `ResearchItem` holds a list of effects. No child table:
  nothing needs more than two.
- **D2** The track and kind CHECKs become implications: `AIRCRAFT` track has kind `AIRCRAFT`, `SERVICES` has
  `SERVICE`, `CARGO` has either; kind `STAFF` is `GENERAL` only, like `FLEET`. The domain repeats them.
- **D3** `GEN-STAFF-2` and `-3` also carry the normal rule of a general level 2 or 3 item, as `GEN-FLEET-*` do.
  `CRG-*` items have none: their prerequisite is `GEN-CARGO-1` (and the smaller freighter).
- **D4** The `CRG-SVC-*` ids and refs fit `VARCHAR(40)`: no column is widened.
- **D5** "A cabin has at least one seat" moves from `CabinLayout` to the check against the model: a passenger model
  refuses an empty cabin, a freighter refuses any seat. Both are `fleet.invalid_cabin`.
- **D6** The demand penalty is part of `DayEffects`, so settlement, forecast and market view use one number. It
  applies to the weekly demand after the characteristic bonuses, floored, before the fare curve and capacity.
- **D7** A penalty outside 0..400 in `cargo.CargoServicesChanged` is not retryable and goes to the DLT.
- **D8** Staff perks are re-read under the workforce lock by every use case that computes wages or costs. A perk
  committed before the lock is therefore always seen, and mini tx 2 closes the remaining window.
- **D9** A redelivery after a crash between the two mini transactions finds the inbox row and still runs mini tx 2,
  which is idempotent: it recomputes, and publishes only when the payroll changed.
- **D10** Staff perks merge the larger total of each kind. The brief also says an older `completedAt` is ignored; a
  strict reading would drop a first training discount that arrives after a newer hiring discount. The larger total
  gives the same result in every order and never lowers a perk.
- **D11** Discounts are limited to 0..99 %, so a cost never becomes 0 (the wallet refuses it); the cover bonus to
  0..1,000.
- **D12** `coverPerManager` is part of `Wages`, because the daily payroll depends on it.
- **D13** The research web state shows two items that can be started, not one: the frontend's interaction asks for
  CRG-KF-20 `AVAILABLE` and accepts any status for the service item.
- **D14** `feature/cargo` was merged at `813e4d3` as soon as `READY-cargo-pacts.md` was there; no conflict.
- **D15** The web states were checked against the web pacts of `feature/cargo-ui` in a scratch copy outside the
  repository, so no `web-*.json` was changed here.
- **D16** `ModelUnlockMigrationTest` now looks at passenger models only; the freighters are in `FreighterMigrationTest`.
