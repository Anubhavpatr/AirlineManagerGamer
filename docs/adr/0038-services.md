# ADR 0038: Services (operations settings, research services track, characteristic points)

- Status: accepted
- Date: 2026-12-15
- Builds on: [ADR 0017](0017-operations-context.md) (operations), [ADR 0026](0026-research-context.md) and
  [ADR 0028](0028-research-upstream-unlocks-and-discounts.md) (research and its upstream effects),
  [ADR 0031](0031-operations-banking-home-progression-upstream.md) (characteristics, spending level),
  [ADR 0019](0019-database-coordination-and-job-leases.md) (coordination), [ADR 0033](0033-pact-contract-testing.md)
  and [ADR 0034](0034-frontend-pacts-and-broker.md) (pacts).
- Contract: `docs/next/round-11-brief.md` PART 1 (S-a to S-e) and the research items of PART 2 F-a (frozen).
- Decision log: `docs/decisions/agent-services.md`.

## Context

**(source)** Services are set per airline and give bonuses or penalties to the characteristics. Each service
has five settings, the middle one neutral, the outer ones specialising the airline; locked settings come from
research, two researches per service with different specialisations. Buying several aircraft at once gives a
discount whose maximum research raises.

**(ours)** Passenger services only (cargo is round 13); three groups of four; settings −2..+2; ±1 open to
everyone, ±2 locked until researched; every number.

## Decision

### Catalogue (operations domain constant)

`ServiceCatalogue` (operations `domain.model`) is the table of S-a: twelve `PassengerService` rows
(`serviceId`, `group`, `main`, `mainPerStep`, `counter` = `VALUE_FOR_MONEY`, `counterPerStep`, `costPerStep`). It is
a Java constant, not a table: it changes only with a release, and both the rule and the API read it.

### Effects (operations)

- `S[c]` = Σ over the twelve services of `setting × mainPerStep` on the main characteristic and
  `−setting × counterPerStep` on the counterweight (`ServiceSettings.points()`).
- `CharacteristicsRule`: every value is `formula + A[c] + S[c]`, rounded half up, clamped 0..1000;
  `SAFETY = 500 + S[SAFETY]` (`A[SAFETY]` is always 0); with no flight `500 + A[c] + S[c]`. The bonuses are
  computed from these values unchanged.
- Cost: `servicesCostPerPassenger = Σ setting × costPerStep` (may be negative) travels in `DayEffects`.
  `RouteDayCalculator` adds `passengers × servicesCostPerPassenger` (both legs) to a line's costs after the
  spending multiplier and floors the line at 0 before the one rounding (each aircraft share the same). Settlement,
  the market view and the estimates use the same function.

### Settings (operations `V6`)

`service_setting_history(player_id, service_id, effective_from_game_day, setting, changed_at_game)`, PK
`(player_id, service_id, effective_from_game_day)`: one row per change, exactly like round 9's spending level.
A change applies from the next game day; a service changes once per game day (`app.operations.service-change-cooldown`,
default `P1D` game time, measured from `changed_at_game`); the settlement of day `D` reads, per service, the newest
row with `effective_from_game_day <= D` (one `DISTINCT ON` query); no row = 0. Changing is free.

Aggregate and locks: one service of one player (its history). The change takes the service's newest row
`PESSIMISTIC_WRITE`, or, with no row, the advisory xact lock `operations.service:<playerId>:<serviceId>` and a
re-read; the PK is the backstop. Checks in order: setting in −2..2 (`operations.invalid_setting`), ±2 unlocked
(`operations.setting_locked`), cooldown (`operations.service_change_cooldown` with `changeableAt`).

### Unlocks (research → operations)

- Research `V2`: track `SERVICES` (CHECK widened), kind `SERVICE` (exactly that track), 24 items
  `SRV-<SERVICE_ID>-PREMIUM|BUDGET` with effect `SERVICE_UNLOCK` (`ref` = `<SERVICE_ID>:PREMIUM|BUDGET`, no value).
  Level 1 (GROUND, CABIN): general level 1 with 2 items done, 400,000 R$, 600 s; level 2 (PARTNERS): general level 2
  with 2 done, 1,200,000 R$, 1,800 s. No bonus item. Research ids may contain `_`.
- Research `V2` also seeds `GEN-FLEET-1..3` (kind `FLEET`, track `GENERAL`, levels 2..4, a chain, each with its
  level's general rule) with effect `PURCHASE_DISCOUNT_CAP_BP` (no ref, `value` = the player's new total cap, a
  total like the study discounts). `FLEET` and `SERVICE` items do not count toward the general level rule and are
  no bonus prerequisite. Fleet consumes the cap ([ADR 0039](0039-multiple-aircraft-orders.md)).
- Operations replicates `SERVICE_UNLOCK` into `service_unlock(player_id, service_id, side, research_id,
  completed_at)`, PK `(player_id, service_id, side)`, `INSERT … ON CONFLICT DO NOTHING`, never updated (unlocks are
  never taken back), read without a lock. Unknown service ids, sides and effect kinds are ignored and logged. The
  replica is its own use case and transaction; its inbox key is a name-based UUID of `service-unlock:<eventId>`,
  so the study discounts of the same event keep their own inbox row.

### Versioning of `research.ResearchCompleted`

Additive, still v1: `track` gains `SERVICES`; effect kinds `SERVICE_UNLOCK` and `PURCHASE_DISCOUNT_CAP_BP`. The
payload record is unchanged (strings). Every consumer already ignores unknown effect kinds (ADR 0028); no consumer
switches on `track` (banking stores it as a string). A consumer that starts reading `track` must accept unknown
values. No new topic, event or version.

### HTTP (operations)

`GET /api/operations/services`, `GET /api/operations/services/catalogue`, `PUT /api/operations/services/{serviceId}`
as in brief S-d; `GET /api/operations/characteristics` gains a top-level `services` map (points per characteristic,
all six). `GET /api/research` lists the new items and gains `totals.purchaseDiscountCapBp` (additive).

### Pacts

- operations ← research: `research.ResearchCompleted v1: service unlock` (consumer in `ResearchEventsPactTest`,
  provider method in `ResearchMessagePactProviderTest`).
- fleet ← research: provider method `research.ResearchCompleted v1: purchase discount cap` (consumer by the fleet
  agent).
- web ← operations: provider states `"… has default services"`, `"… has services with a pending change"`,
  `"… has the LOUNGES premium setting unlocked"`, `"… changed LOUNGES today"` in `WebHttpPactProviderTest`.

## Consequences

- A player's characteristics and day costs now depend on up to twelve history rows; reads are plain and
  per player-day, like the spending level.
- Cargo services, a second, better version of each services research and the services bonus item are deferred
  (brief "Out of scope"); adding them is a new research migration and new catalogue rows (and, for cargo, a new
  context in round 13).
- The catalogue lives in code: changing a number is a release, and the frontend reads it from
  `GET /api/operations/services/catalogue`, never from its own copy.
