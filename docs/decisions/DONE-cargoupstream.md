# DONE: cargo upstream agent (round 13, Part 2)

Branch `feature/cargo-upstream`, base `fb9c140`, with `feature/cargo` merged at `813e4d3`. Not pushed. Parts A and B are
both done; nothing was dropped. Decision log: `agent-cargoupstream.md`. Design: ADR 0045.

## Built

| Service | Migration | What |
|---|---|---|
| research | `V3__cargo_track_and_staff_perks.sql` | track `CARGO` (three freighters, six cargo services with two effects each), `GEN-STAFF-1..3` |
| fleet | `V9__freighters.sql` | KF-20, AF-60, AF-120; a cabin or cargo, never both; no seats on a freighter; `cargoTonnes` on the API and on `fleet.AircraftAssigned` |
| operations | `V8__cargo_demand_penalty.sql` | freighters ignored; `cargo.CargoServicesChanged` lowers passenger demand from the next game day, in settlement and forecast |
| staff | `V3__research_perks.sql` | hiring and training discounts, manager cover 40 + bonus; two mini transactions; `perks` on `GET /api/staff` |
| wallet | none | cash-flow category `cargo` |

## Pacts

| Consumer ← provider | Interactions | Provider side |
|---|---|---|
| operations ← cargo | `cargo.CargoServicesChanged v1` | cargo agent |
| wallet ← cargo | `cargo.revenue` credit, `cargo.loss` debit | cargo agent |
| operations ← fleet | `fleet.AircraftAssigned v1: freighter` | here, verified |
| staff ← research | `research.ResearchCompleted v1: staff perks` | here, verified |
| cargo ← fleet | `fleet.AircraftAssigned v1: freighter`, `fleet.AircraftUnassigned v1` | here, verified |
| cargo ← research | `cargo unlocked`, `cargo service unlock` | here, verified |
| web ← fleet, research, staff, wallet | five new states (`READY-upstream-api.md`) | here; verified in a scratch copy against `feature/cargo-ui` at `89a368a` |

`./gradlew pactConsumerTests` was run twice on the final code; neither run changed a pact file.

## Checked locally

`build` of research, fleet, operations, staff, wallet and cargo: unit, web-slice, ArchUnit and Pact provider tests pass.

## Not verified locally (needs CI)

No Docker was used, by rule. These tests compile but have never run:

- New: `CargoTrackMigrationTest` (research V3), `FreighterMigrationTest` (fleet V9), `DemandPenaltyMigrationTest`
  (operations V8), `ResearchPerksMigrationTest` (staff V3), and
  `StaffIntegrationTest.researchPerksLowerTheCostsAndRaiseTheCover`.
- Changed: `ServicesTrackMigrationTest` (stops at V2), `ModelUnlockMigrationTest` (passenger models only),
  `FleetServiceIntegrationTest` (15 models), `StaffIntegrationTest` (three migrations), `CashFlowIntegrationTest`
  (11 categories).
- So none of the four migrations has been applied to a real PostgreSQL yet. Research V3 and fleet V9 deserve a look
  first: both find unnamed CHECKs by the text PostgreSQL prints for them.
- The new JPA mappings and native `ON CONFLICT` inserts (`cargo_demand_penalty_history`, `research_perk`,
  `cargo_tonnes`, `second_effect_ref`).
- No integration test sends `cargo.CargoServicesChanged` or a freighter through Kafka into operations; listeners and use
  cases are covered by unit tests with fakes.

## Deviations from the brief

- Staff perks: an event with an older `completedAt` can still raise another kind (D10). The larger total always wins.
- Discounts are limited to 0..99 % and the cover bonus to 0..1,000 (D11).
- The research web state has two items that can be started, as the frontend's pact asks (D13).

## For the integrator

- `feature/cargo` (`6722f0d`) already contains everything of this branch except this report. `feature/cargo-ui` still has
  to be merged; it edits `ARCHITECTURE.md` too.
- This branch has `feature/cargo` only up to `813e4d3`, so the cargo agent's provider tests (operations ← cargo,
  wallet ← cargo) are on `feature/cargo`, not here.
