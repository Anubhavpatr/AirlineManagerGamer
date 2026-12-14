# READY: training (round 12 part 1, training agent)

Branch `feature/training`. Operations (V7, the training replica, `T[c]`, the `training` block) and staff (V2,
levels, the training saga, managers, the API) are built and green in `./gradlew :services:staff-service:build
:services:operations-service:build :services:wallet-service:build`. The finance agent can merge this branch now;
the frontend agent can merge it and run `npm run test:pact` against the provider states below.

## For the finance agent: `DayCharacteristics` (operations)

```java
public DayCharacteristics(FlownAircraftReplica replica, RouteMarketRepository markets, SpendingLevels spending,
                          CharacteristicAllocations allocations, ServiceSettingsRepository services,
                          TrainingPointsHistory training,           // NEW (round 12), after services
                          DaySettlement daySettlement, CharacteristicsRule rule)

public Day of(PlayerId playerId, LocalDate day)                          // unchanged
public ServiceSettings servicesOn(PlayerId playerId, LocalDate day)      // unchanged
public Map<Characteristic, Integer> trainingOn(PlayerId playerId, LocalDate day)   // NEW: T[c] in force that day
public CharacteristicsRule rule()                                        // unchanged

public record Day(LocalDate day, List<FlownSegment> segments, Map<RouteId, RouteMarket> markets,
                  SpendingLevel level, Map<Characteristic, Integer> allocated, ServiceSettings services,
                  CharacteristicValues values, DayEffects effects,
                  Map<Characteristic, Integer> training)                 // NEW last component: T[c], all six
```

- The bean is built in `config/UseCaseConfig.java` (`dayCharacteristics(...)` takes a `TrainingPointsHistory`);
  the in-memory fake for tests is `InMemoryFakes.TrainingPointsFake` (`OperationsHarness.trainingPoints`).
- `CharacteristicsRule.compute(flights, level, allocated, services, training)` is the new full overload; the
  older overloads pass an empty `training` and are unchanged.
- `T[c]` of day `D` = the newest `training_points_history` row with `effective_from_game_day <= D` (0 without a
  row). For the forecast, `of(player, day)` already uses the training points in force that day as far as known.
- Shared files: in `UseCaseConfig.java` my block is `// --- staff training points (round 12 part 1, T-f; training
  agent)`; in `WebHttpPactProviderTest.java` it is `// --- round 12 part 1 (brief T-h, training agent)`.

## Operations API: `GET /api/operations/characteristics` (additive `training`)

```json
{ "gameDay": "2026-12-14", "spendingLevel": -100, "spendingChangeableAt": "2026-12-15T10:00:00Z",
  "values": { "...": "six" }, "researchPoints": { "...": "five" }, "bonuses": { "...": "unchanged" },
  "services": { "VALUE_FOR_MONEY": 0, "COMFORT": 0, "RELIABILITY": 0, "ONBOARD_EXPERIENCE": 0, "EXTRAS": 0, "SAFETY": 0 },
  "training": { "VALUE_FOR_MONEY": 10, "COMFORT": 0, "RELIABILITY": 20, "ONBOARD_EXPERIENCE": 0, "EXTRAS": 0, "SAFETY": 30 } }
```

`training`: today's `T[c]`, all six keys, integers `>= 0` (0 everywhere without training). Always present.

**Provider state** (operations `WebHttpPactProviderTest`): `"player 11111111-2222-4333-8444-555555555555 is logged
in and has training points"`: game day 2026-12-14 (Monday), spending level −100, changeable at
2026-12-15T10:00:00Z, research points `COMFORT` 40, no flights, `training` `VALUE_FOR_MONEY` 10, `RELIABILITY` 20,
`SAFETY` 30, the other three 0 (so `values` are 510, 540, 520, 500, 500, 530).

## Staff API (staff-service, `/api/staff/**`, JWT required)

### `GET /api/staff` (round 10 body plus, additive)

```json
{
  "jobs": 37, "agencyWorkers": 27, "permanentWorkers": 10, "idleWorkers": 0, "dailyPayroll": 3840,
  "wages": { "agencyPerDay": 120, "permanentPerDay": 60, "hiringCost": 300,
             "entryPerDay": 70, "professionalPerDay": 85, "managerPerDay": 160,
             "trainingCost": { "ENTRY": 400, "PROFESSIONAL": 900, "MANAGER": 2500 } },
  "byAsset": { "hubs": 25, "routes": 6, "aircraft": 6 },
  "pendingHiring": null,
  "levels": { "recruits": 10,
              "entry": { "GROUND": 0, "CABIN": 0, "COMMERCIAL": 0, "TECHNICAL": 0 },
              "professional": { "GROUND": 0, "CABIN": 0, "COMMERCIAL": 0, "TECHNICAL": 0 },
              "managers": 0 },
  "training": {
    "areas": [
      { "area": "GROUND", "characteristics": ["RELIABILITY", "SAFETY", "VALUE_FOR_MONEY"], "entry": 0, "professional": 0,
        "gauges": [ { "characteristic": "RELIABILITY", "units": 0, "size": 40, "points": 0 },
                    { "characteristic": "SAFETY", "units": 0, "size": 40, "points": 0 },
                    { "characteristic": "VALUE_FOR_MONEY", "units": 0, "size": 40, "points": 0 } ] },
      { "area": "CABIN", "characteristics": ["COMFORT", "ONBOARD_EXPERIENCE", "SAFETY"], "...": "" },
      { "area": "COMMERCIAL", "characteristics": ["EXTRAS", "VALUE_FOR_MONEY", "COMFORT"], "...": "" },
      { "area": "TECHNICAL", "characteristics": ["SAFETY", "RELIABILITY", "ONBOARD_EXPERIENCE"], "...": "" }
    ],
    "points": { "VALUE_FOR_MONEY": 0, "COMFORT": 0, "RELIABILITY": 0, "ONBOARD_EXPERIENCE": 0, "EXTRAS": 0, "SAFETY": 0 },
    "pending": null
  },
  "managers": { "managers": 0, "coverPerManager": 40, "covered": 0, "savingPerDay": 0, "overRatio": false,
                "surchargePerDay": 0 }
}
```

- `gauges[].units` is the gauge's **whole fill** (`e + p`, `p`, `floor(p / 2)`), not modulo 40; `points` =
  `10 × floor(units / 40)` (decision D9). `training.points` = `T[c]` (sum over areas, capped at 150).
- `training.pending` is the training body below (status `PAYMENT_PENDING`) or `null`.
- `managers.savingPerDay` = `covered × 6`; `surchargePerDay` = `managers × 40` when `overRatio`, else 0.
- Before the first asset: all zeros, four areas with empty gauges, `pending` `null`.

### `POST /api/staff/training` body `{ "area": "GROUND", "step": "ENTRY", "workers": 10 }`

`202`:
```json
{ "requestId": "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9ecc", "area": "GROUND", "step": "ENTRY", "workers": 10,
  "cost": 4000, "status": "PAYMENT_PENDING", "trained": null }
```

Errors (ProblemDetail with `code`), checked in this order: `staff.invalid_area` 400 (missing or not one of
`GROUND`, `CABIN`, `COMMERCIAL`, `TECHNICAL`), `staff.invalid_training_step` 400 (missing or not `ENTRY`,
`PROFESSIONAL`, `MANAGER`), `staff.invalid_workers` 400 (missing, < 1 or > 1,000), `staff.training_pending` 409,
`staff.not_enough_trainable_workers` 409 (more than the recruits for `ENTRY`, the area's entry workers for
`PROFESSIONAL`, the area's professionals for `MANAGER`). A malformed body is `request.invalid` 400.

### `GET /api/staff/training/{requestId}`

The same body; `status` `PAYMENT_PENDING | TRAINED | REJECTED | TIMED_OUT`; `trained` the workers actually
trained (`null` unless `TRAINED`; may be below `workers` when fewer were eligible at payment, the rest
refunded). Unknown, malformed or another player's id: 404 `staff.training_not_found`.

## Staff provider states (staff `WebHttpPactProviderTest`, player `11111111-2222-4333-8444-555555555555`)

`POST /api/staff/training` is answered by the **real domain** (`Workforce.requestTraining`) on the state's
workforce, with request id `0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9ecc`, so any body gets the real answer.
`GET /api/staff/training/{id}` answers the state's training **under the asked id** (GROUND, ENTRY, 10 workers,
cost 4,000, requested 2026-12-14T10:00:00Z), or 404 where the state has none.

| State | `GET /api/staff` | `POST /training` | `GET /training/{id}` |
|---|---|---|---|
| `"player … is logged in and has untrained staff"` | 37 jobs (25/6/6), 27 agency, 10 recruits, payroll 3,840, `training.pending` null, managers 0 | `GROUND`/`ENTRY`/1..10 → 202 (cost `workers × 400`); bad area, step or workers → the three 400s; `ENTRY` with `workers` 11..1000 (e.g. 500) → 409 `staff.not_enough_trainable_workers`; `PROFESSIONAL` or `MANAGER` → 409 not enough | 404 `staff.training_not_found` for any id |
| `"… and has a training being paid"` | as above, `training.pending` non-null (`PAYMENT_PENDING`, `trained` null) | any valid body → 409 `staff.training_pending` | `PAYMENT_PENDING`, `trained` null |
| `"… and has trained staff and a manager"` | 37 jobs, 125 permanent (4 recruits, GROUND 40 entry and 80 professionals, 1 manager), 0 agency, 88 idle; GROUND gauges 120/80/40 units, 30/20/10 points; `training.points` RELIABILITY 30, SAFETY 20, VALUE_FOR_MONEY 10; managers `{1, 40, 40, 240, true, 40}`; payroll 4×60 + 40×70 + 80×85 + 200 − 240 = 9,800 | real domain (e.g. `GROUND`/`MANAGER`/1..80 → 202) | `TRAINED`, `trained` 10 |
| `"… and has a rejected training"` | the untrained staff | as untrained | `REJECTED`, `trained` null |
| `"… and has a timed-out training"` | the untrained staff | as untrained | `TIMED_OUT`, `trained` null |

## Messages

- `staff.TrainingPointsChanged` v1 on `staff.workforce.events.v1`, key `playerId`, aggregate `Workforce`:
  `{ "playerId", "points": { six integers >= 0 }, "changedAt": ISO instant }`; only when `T[c]` changed.
- `wallet.DebitRequested` v1 `staff.training` in CASH (request id = the training's); refunds use `staff.refund`.
- Pacts committed: `operations-service-staff-service.json` (`staff.TrainingPointsChanged v1`),
  `wallet-service-staff-service.json` (`wallet.DebitRequested v1: staff.training in CASH`), both verified in staff's
  `StaffMessagePactProviderTest`.
