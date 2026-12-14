# ADR 0031: Operations, Banking and Home changes for progression (loan charges, spending level, characteristics, standing on Home)

- Status: accepted
- Date: 2026-12-14
- Builds on: [ADR 0017](0017-operations-context.md) and [ADR 0023](0023-operations-upstream-and-home.md)
  (daily results and their Home block), [ADR 0027](0027-banking-context.md) (loans),
  [ADR 0030](0030-progression-context.md) (progression), [ADR 0019](0019-database-coordination-and-job-leases.md).
- Contract: `docs/next/round-9-brief.md` Part 2, sections B1–B6 (frozen).
- Decision log: `docs/decisions/agent-progression.md` (D1–D16, D26–D28).

## Context

**(source)** The structural profit is the previous day's revenue minus costs minus one seventh of
each weekly charge, including the weekly loan repayments. An expenses scale −500..+500 lowers or
raises per-flight costs. Seven passenger characteristics, valued 0..1000, move demand by route type
or class. Home shows the previous day's finances, the ranking trend and the results over seven days.

**(ours) Ownership.** Operations owns the characteristics (every input and effect is Operations data)
and the structural profit (it owns the daily result). Progression owns the stars, the ranking and
the points pool.

## Decision

### B1. Loan charges (Operations `V4`)

Operations consumes `banking.loan.events.v1` into `loan_charge(loan_id PK, player_id,
weekly_payment, status, changed_at)`: `LoanDisbursed` → `ACTIVE`, `LoanTermsChanged` → new payment
when `changedAt` is newer, `LoanRepaid` → `CLOSED`, `LoanDefaulted` → `DEFAULTED` (still charged).
At settlement `loanCharges = floorDiv(Σ weeklyPayment of ACTIVE and DEFAULTED loans, 7)` is stored on
the daily result; `structuralProfit = profit − loanCharges` is derived. Money is unchanged: the wallet
settles `profit`, banking debits installments weekly. `DailyResultSettled` and `DailyResultUnpaid`
gain additive `loanCharges` and `structuralProfit`; the unpaid event also `profit`, `revenue`,
`costs` (`profit` keeps its round 7 meaning `revenue − costs`).

### B2. `banking.LoanTermsChanged` v1

Published through banking's outbox whenever a disbursed loan's weekly payment changes (repayment,
shortening, penalty): `loanId`, `playerId`, `weeklyPayment`, `weeksLeft`, `remaining`, `reason`,
`changedAt`. No migration.

### B3. Spending level (Operations `V3`)

`PUT /api/operations/spending { level }`, −500..+500, from the next game day, once per game day
(`operations.spending_change_cooldown` 409 with `changeableAt`, `operations.spending_out_of_range`
400), in `spending_level_history`. Every cost of the day × `(10,000 + level) / 10,000` before the
round 7 rounding. First row under advisory lock `operations.spending:<playerId>`, then the newest row
`PESSIMISTIC_WRITE`. `V3` also adds `flown_aircraft.round_trip_minutes`.

### B4–B5. Passenger characteristics

A pure `CharacteristicsRule` of one game day's segments, fares, spending level and the allocated
research points (replica `characteristic_allocation`, larger total wins, one conditional upsert)
gives the six values (clamped 0..1000) and their bonuses (demand in basis points, extra revenue per
passenger). `GET /api/operations/characteristics`; `GET /api/operations/results` gains
`loanCharges` and `structuralProfit`.

### B6. Home (`V9`)

`GET /api/home/me` gains, additive and nullable, `standing` (from `StarsChanged` and `RankRecorded`,
lock `home.standing:<playerId>`, the last seven positions in `home_rank_position`) and
`operations.lastSevenDays` (`home_result_day`, written under the existing operations projection
lock). An older game day than the block's day still fills the strip (its event is applied); a day
older than the strip is stale. An unpaid day with the round 9 fields shows `revenue`, `costs` and the
event's `profit`.

### Contracts (ADR 0033)

operations ← banking (four loan events), operations ← progression (allocations), home-view ←
progression (stars and rank, with and without previous values), home-view ← operations (settled with
`structuralProfit`, unpaid with and without the day figures); provider verifications in operations
and banking.

## Open point: extending a loan's term

**(source)** describes extending a loan in one-week steps without lowering the rate; round 8 built
shortening instead. Round 9 changes nothing. Decision for round 10: offer extend, keep or drop
shorten. `LoanTermsChanged.reason` would gain an `EXTEND` value (additive).

## Deferred

`SAFETY` bonuses; cargo characteristics; services research and staff as sources of points; payroll,
rent and taxes in the structural profit.

## Consequences

- The structural profit is accounting only and never moves money; a loan taken today weighs on
  tomorrow's settlement.
- Characteristics are recomputed per game day from stored data, so a settlement can be replayed.
- Home's operations projection applies events about older days (the strip); its block still shows
  only the newest day.
