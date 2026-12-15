# ADR 0041: Staff training and managers (levels, training areas, gauges, training points)

- Status: accepted
- Date: 2026-12-15
- Builds on: [ADR 0035](0035-staff-context.md) (staff, the hiring saga), [ADR 0036](0036-payroll-and-loan-extension.md)
  (payroll, the operations payroll replica), [ADR 0038](0038-services.md) (characteristic terms per game day),
  [ADR 0019](0019-database-coordination-and-job-leases.md) (coordination), [ADR 0033](0033-pact-contract-testing.md)
  and [ADR 0034](0034-frontend-pacts-and-broker.md) (pacts).
- Contract: `docs/next/round-12-brief.md` PART 1 (T-a to T-h, frozen).
- Decision log: `docs/decisions/agent-training.md` (D1 to D14 and later entries).

## Context

**(source)** A player hires agency workers for good, then trains them to unlock characteristic bonuses; trained
staff cost more per day; managers make the payroll cheaper up to a ratio.

**(ours)** Four training areas, three levels above the recruit, gauges that turn headcounts into characteristic
points, one top level (manager) that saves on the payroll. Every number is frozen in the brief.

## Decision

### Levels (staff domain)

`Workforce` keeps `permanent` as the total and splits it into `StaffLevels`: `recruits`, `entry[area]`,
`professional[area]`, `managers`, with `permanent = recruits + Σ entry + Σ professional + managers` (a CHECK in
the database too). Hiring adds recruits. Every level holds a job, so `agency` and `idle` are as in round 10.
Retirement takes recruits first, then entry, then professionals, then managers (areas in `TrainingArea` order).

### Training areas (domain constant)

`TrainingAreas` holds the T-b table: `GROUND` (RELIABILITY, SAFETY, VALUE_FOR_MONEY), `CABIN` (COMFORT,
ONBOARD_EXPERIENCE, SAFETY), `COMMERCIAL` (EXTRAS, VALUE_FOR_MONEY, COMFORT), `TECHNICAL` (SAFETY, RELIABILITY,
ONBOARD_EXPERIENCE). A Java constant, not a table: it only changes with a release. Staff has its own
`Characteristic` enum (the six names); it does not import operations' classes.

### The training saga

`POST /api/staff/training {area, step, workers}` validates area, step, workers 1..1,000, no pending training, then
eligibility (`ENTRY` from recruits, `PROFESSIONAL` from the area's entry workers, `MANAGER` from its professionals);
records a `TrainingRequest` (`PAYMENT_PENDING`, cost `workers × cost(step)`: 400, 900, 2,500) and a
`wallet.DebitRequested` `staff.training` in CASH. The training request is a child entity of the `Workforce`
aggregate (like the hiring request) in `training_request`; a partial unique index keeps one pending per player.

- `WalletDebited` → `TRAINED`: the workers move one level up at once, capped at those still eligible; the excess is
  refunded once (`wallet.CreditRequested` `staff.refund`, id v5 `staff.refund:<requestId>`).
- `WalletDebitRejected` → `REJECTED`.
- No answer within `app.staff.payment-timeout` (2 min) → `TIMED_OUT`; a later debit is refunded in full.

The timeout is a **second claim** of the existing `HiringTimeoutJob` under the same lease
`staff.hiring-timeout`, after the hiring batches: `FOR UPDATE OF w SKIP LOCKED` on the workforce rows with an
overdue pending training (≤ 25 per batch, ≤ 40 batches), domain re-check `Workforce.timeOutTraining`.

Lock order: the workforce row `PESSIMISTIC_WRITE`, then its training rows, which are only read or written under
it. Hiring, training, retirement, jobs and wallet answers for one player are therefore serialised on one row.

### Gauges and training points

Per area: gauge A fills with `entry + professional` units, gauge B with `professional`, gauge C with
`floor(professional / 2)`; every 40 units give 10 points to the gauge's characteristic. `T[c]` is the sum over the
areas, capped at 150. The points are **derived** from the headcounts, never accumulated: retiring trained staff
lowers them. Managers give no points.

When `T[c]` changes (a training paid, a retirement), the domain records `staff.TrainingPointsChanged` v1
(`playerId`, `points` with all six characteristics, `changedAt`) on `staff.workforce.events.v1`, key `playerId`.

### Wages and managers

Wages per day are configuration (`app.staff.wages.*`): agency 120, recruit 60, entry 70, professional 85,
manager 160. Manager rules are domain constants (`ManagerRules`): each manager covers 40 non-manager permanent
workers, each covered one costs 6 less a day; past the ratio every manager costs 40 more a day.

`dailyPayroll = agency × 120 + recruits × 60 + entry × 70 + professionals × 85 + managers × 160 − covered × 6
(+ managers × 40 when over the ratio)`, floored at 0. V2 stores the level wages on the row (defaults as above) so
a payroll computed with them can be recomputed. `staff.WorkforceChanged` is also recorded when only the daily
payroll changed (a training), so operations' payroll replica stays right; its payload is unchanged (v1).

### Operations: training points in the characteristics

Operations replicates the event into `training_points_history` (V7): PK `(player_id, effective_from_game_day)`,
the effective day being the game day of `changedAt` (its `game_clock` replica) + 1. Insert-if-absent, else the
row `PESSIMISTIC_WRITE` and replaced only by a newer `changedAt`; inbox by `eventId`; a payload without all six
points goes to the DLT. The characteristics of day D add `T[c]` of the newest row on or before D:
`formula + A + S + T`, clamped as before. `DayCharacteristics` takes the history (new constructor parameter after
the services repository), its `Day` carries `training`, and `GET /api/operations/characteristics` gains an
additive `training` object.

### API (additive)

`GET /api/staff` gains `levels`, `training` (`areas` with their gauges, `points`, `pending`), `managers` and the
level wages and training costs inside `wages`; `GET /api/staff/training/{requestId}` polls a training. Errors:
`staff.invalid_area`, `staff.invalid_training_step` (400), `staff.training_pending`,
`staff.not_enough_trainable_workers` (409), `staff.training_not_found` (404). Shapes in
`docs/decisions/READY-training.md`.

## Consequences

- One lock root per player in staff: no new deadlock cases, at the price of serialising a player's staff actions
  (they are rare and short).
- Training points take effect from the next game day, like services and the spending level: a day's
  characteristics never change after it starts.
- Because points are derived, a retirement can take points away; the retirement order (recruits first) protects
  them as far as possible.
- `WorkforceChanged` is now published on payroll-only changes too; consumers already take the newer `changedAt`.
- Round 10 rows migrate as recruits with unchanged payroll (recruit wage = the old permanent wage).

## Pacts

- Message: operations ← staff `staff.TrainingPointsChanged v1`; wallet ← staff
  `wallet.DebitRequested v1: staff.training in CASH`; both verified by staff's `StaffMessagePactProviderTest`.
- HTTP (web consumer, written by the frontend agent): staff provider states `… has untrained staff`, `… has a
  training being paid`, `… has trained staff and a manager`, `… has a rejected training`, `… has a timed-out
  training`; operations `… and has training points`.
