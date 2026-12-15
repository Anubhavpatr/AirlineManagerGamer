# ADR 0045: Cargo upstream (research track, freighters, demand penalty) and staff research perks

- Status: accepted
- Date: 2026-12-15
- Builds on: [ADR 0026](0026-research-context.md) and [ADR 0028](0028-research-upstream-unlocks-and-discounts.md)
  (research effects and unlocks), [ADR 0011](0011-fleet-context.md) and [ADR 0039](0039-multiple-aircraft-orders.md)
  (fleet), [ADR 0038](0038-services.md) (services track, day effects), [ADR 0041](0041-staff-training-and-managers.md)
  (staff levels, managers, training points), [ADR 0019](0019-database-coordination-and-job-leases.md) (coordination),
  [ADR 0033](0033-pact-contract-testing.md) and [ADR 0034](0034-frontend-pacts-and-broker.md) (pacts).
- Contract: `docs/next/round-13-brief.md` PART 2 (U-a to U-g, frozen). The cargo context itself is PART 1.
- Decision log: `docs/decisions/agent-cargoupstream.md`.

## Context

**(source)** Cargo has its own research area after the general cargo option. Freighters carry no passengers and their
capacity is in tonnes. Specialised cargo services cost passenger demand. Staff research eases hiring and training.

**(ours)** Every model, cost, duration, percentage and the size of the penalty.

## Decision

### Research (`V3`)

- Track `CARGO`, nine items on level 1, all behind `GEN-CARGO-1`: three freighters (`AIRCRAFT_UNLOCK`, each also behind
  the smaller one) and six cargo services. A service item unlocks both sides, so it has two `CARGO_SERVICE_UNLOCK`
  effects. `research_item` gains a nullable `second_effect_ref` of the same kind; the domain holds a list of effects.
- Kind `STAFF`, `GENERAL` track only, not counted for the next level (as `FLEET`): `GEN-STAFF-1..3` with
  `HIRING_DISCOUNT_PERCENT` 20, `TRAINING_DISCOUNT_PERCENT` 25, `MANAGER_COVER_BONUS` 10. The value is the player's
  new total.
- `research.ResearchCompleted` stays v1: the track and the kinds are additive.

### Fleet (`V9`)

- `aircraft_model` and `aircraft` gain `cargo_tonnes` (default 0). `CHECK ((cabin_units > 0) <> (cargo_tonnes > 0))`
  on both tables: a passenger aircraft or a freighter, never both, never neither. Existing rows keep 0.
- "At least one seat" moved from `CabinLayout` to the check against the model. A passenger model refuses an empty
  cabin and a freighter refuses any seat, both with `fleet.invalid_cabin`.
- Nothing else differs for a freighter: research gate, orders of 1 to 10, delivery, calendar, checks, sale.
- `fleet.AircraftAssigned` v1 gains `cargoTonnes`; the fleet API gains it on models and aircraft.

### Operations (`V8`)

- An assignment with `cargoTonnes > 0` is ignored, so no segment exists and the later unassignment changes nothing.
- `cargo_demand_penalty_history` replicates `cargo.CargoServicesChanged`: the penalty (0..400 bp) applies from the game
  day after `changedAt`; per day the newer `changedAt` wins. Anything outside 0..400 goes to the DLT.
- The penalty is part of `DayEffects`: `floor(boosted × (10,000 − bp) / 10,000)` on the weekly demand of each class,
  after the characteristic bonus, before fares and capacity. Settlement, forecast and market view share it.

### Staff (`V3`)

- `research_perk`: one row per player with the three totals. Each total only grows, so order does not matter.
- Two mini transactions per event: (1) inbox and `research_perk`; (2) the workforce recomputed under its
  `PESSIMISTIC_WRITE`, `WorkforceChanged` only when the payroll changed. The second runs on every delivery, also of a
  duplicate, so a crash between the two is repaired by the redelivery.
- Cost per worker `cost − floor(cost × percent / 100)`, fixed when the request is made. Cover per manager
  `40 + bonus` in both the coverage and the ratio.
- Use cases read the perks after they lock the workforce. A perk committed before that lock is seen; one committed
  after it is applied by step 2, which waits for the same lock.
- `GET /api/staff` gains `perks`; `wages`, `trainingCost` and `coverPerManager` show the effective values.

### Wallet

- `cargo.revenue` and `cargo.loss` are the cash-flow category `cargo`. No migration.

## Consequences

- A model is a passenger model or a freighter; a combined aircraft would need a new decision.
- A penalty changes a day only from the next game day, so a settled day is never recalculated.
- The effects of one item share one kind; an item with three effects or mixed kinds needs a child table.
- A discount is capped at 99 %, because the wallet only takes positive amounts.
- Operations reports nothing about freighters: their revenue and costs belong to cargo.

## Alternatives considered

- **A seat-less aircraft flag instead of tonnes.** Cargo needs the capacity; the tonnes already say it.
- **One transaction for perks and workforce.** It would hold the inbox, the perk row and the workforce together, two
  aggregates in one transaction.
- **The penalty as a seventh characteristic input.** It would change scores and bonuses the player sees, not demand.
