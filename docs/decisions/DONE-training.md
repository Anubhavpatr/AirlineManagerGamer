# DONE: training (round 12 part 1, training agent)

Branch `feature/training` (not pushed). Contract `docs/next/round-12-brief.md` PART 1, T-a to T-h. ADR
[0041](../adr/0041-staff-training-and-managers.md); decisions D1 to D19 in `agent-training.md`; API shapes and
provider states in `READY-training.md`.

## Built

- **Operations**: V7 `training_points_history`; `staff.TrainingPointsChanged` v1 in `StaffEventsListener`
  (inbox, effective from the next game day, newer `changedAt` wins, all six points required or DLT);
  `T[c]` in `CharacteristicsRule` (`formula + A + S + T`) and `DayCharacteristics` (new constructor parameter,
  `Day.training`, `trainingOn`); additive `training` object in `GET /api/operations/characteristics`.
- **Staff**: V2 (level columns, round 10 permanent workers become recruits, level wages, CHECK that levels add up,
  `training_request` with one pending per player); `StaffLevels`, `TrainingAreas`, `TrainingGauges`,
  `ManagerRules`, `TrainingCosts`; wages per level and the T-e payroll with managers; retirement order; the
  training saga (`POST /api/staff/training`, `GET /api/staff/training/{id}`, wallet answers, cap and refund,
  timeout as a second claim of `staff.hiring-timeout`); `staff.TrainingPointsChanged` v1; additive `levels`,
  `training`, `managers` blocks and level wages / training costs in `GET /api/staff`; new error codes.
- **Wallet**: `staff.training` → cash-flow category `staff`.
- **Docs**: ADR 0041, ARCHITECTURE.md sections 3 (staff and operations rows, context map, glossary: Level,
  Training area, Gauge, Manager) and 7 (topic, event, consumer rows), ADR 0019 rows, feature inventory row 15.

## Pact pairs

| Consumer ← provider | Interaction | Verified by |
|---|---|---|
| operations ← staff | `staff.TrainingPointsChanged v1` | staff `StaffMessagePactProviderTest` |
| wallet ← staff | `wallet.DebitRequested v1: staff.training in CASH` | staff `StaffMessagePactProviderTest` |
| web ← staff | states `… has untrained staff`, `… has a training being paid`, `… has trained staff and a manager`, `… has a rejected training`, `… has a timed-out training` | staff `WebHttpPactProviderTest` (interactions: frontend agent) |
| web ← operations | state `… and has training points` | operations `WebHttpPactProviderTest` (interactions: frontend agent) |

No `contracts/pacts/web-*.json` edited. `./gradlew pactConsumerTests` run twice; the second run changed nothing.

## Checks run here

`./gradlew :services:staff-service:build :services:operations-service:build :services:wallet-service:build`:
green (staff 161, operations 322, wallet 191 tests, 0 failures; unit, application, web slice, ArchUnit, Pact).

## Needs CI (Testcontainers, not run here by rule)

- staff `TrainingMigrationTest` (V2 on round 10 rows, the levels CHECK, `training_request` constraints).
- staff `StaffIntegrationTest`: training through Kafka and the wallet, `TrainingPointsChanged` on a full gauge,
  concurrent training timeouts with a late debit refunded; migrations now V1 + V2.
- operations `TrainingPointsMigrationTest` (V7).

## Deviations and choices worth a look

- Gauge `units` in the API is the whole fill (`e + p`, `p`, `floor(p / 2)`), not modulo 40 (D9): the frontend
  can show `units mod 40`.
- `WorkforceChanged` is also published when only the daily payroll changed (D8), so the operations payroll
  replica follows trainings; payload unchanged.
- Manager cover, saving and surcharge are domain constants, wages and training costs configuration (D7).
- The staff web provider states run the real domain for the POST (D16), so any request body gets the real answer.
