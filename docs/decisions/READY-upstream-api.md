# READY: upstream endpoints and web pact states (round 13, Part 2)

On branch `feature/cargo-upstream`. All fields are additive; nothing existing changed its name or type.

| Endpoint | Addition |
|---|---|
| `GET /api/fleet/models`, `/models/{id}` | `cargoTonnes` (int; above 0 for a freighter, whose `cabinUnits`, `maxBusiness` and `maxFirst` are 0) |
| `GET /api/fleet/aircraft`, `/aircraft/{id}` and every answer with an aircraft | `cargoTonnes` (int, 0 for a passenger aircraft) |
| Orders and cabin changes of a freighter | `economy`, `business`, `first` all 0, else 400 `fleet.invalid_cabin` |
| `GET /api/research` | track `CARGO`, kind `STAFF`, effects `CARGO_SERVICE_UNLOCK` (two per `CRG-SVC-*` item), `HIRING_DISCOUNT_PERCENT`, `TRAINING_DISCOUNT_PERCENT`, `MANAGER_COVER_BONUS` |
| `GET /api/staff` | `perks: { hiringDiscountPercent, trainingDiscountPercent, managerCoverBonus }` (zeros without research); `wages.hiringCost`, `wages.trainingCost`, `managers.coverPerManager` are the effective values |
| `GET /api/wallets/me/summary` | category `cargo`, before `other` |
| operations | no API change |

## Web provider states (exact, after `player 11111111-2222-4333-8444-555555555555 is logged in`)

| Provider | State | Content |
|---|---|---|
| fleet | ` and sees a freighter in the catalogue` | KS-40, KF-20 (20 t, locked) and AF-60 (60 t, locked) |
| fleet | ` and has a freighter in service on route DXB-LHR` | list and detail of one AF-60, no seats, 60 t |
| research | ` and sees the cargo track` | CRG-KF-20 `AVAILABLE`, CRG-AF-60 `LOCKED`, CRG-SVC-COLD_CHAIN `AVAILABLE` |
| staff | ` and has staff research perks` | perks 20 / 25 / 10, hiring cost 240, training 300 / 675 / 1,875, cover 50 |
| wallet | ` and has cargo income` | `cargo` income 56,304, count 1 |

The states were verified against the web pacts of `feature/cargo-ui` (commit `89a368a`) in a scratch copy. Those pact
files are not on this branch.
