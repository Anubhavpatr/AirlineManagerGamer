# Agent 1 (services), round 11: decision log

Branch `feature/services`. Contract: `docs/next/round-11-brief.md` PART 1 (S-a to S-e) and the research
items of PART 2 F-a (`GEN-FLEET-*`). Standing rule: no questions to the user; every choice is the
recommended one and written here.

## 1. Plan

### Research (`V2__services_track_and_fleet_purchasing.sql`)

- Widen `research_item.track` CHECK to `GENERAL | AIRCRAFT | SERVICES` and `kind` CHECK to add `SERVICE`
  and `FLEET` (drop the auto-named column constraints `research_item_track_check` and
  `research_item_kind_check`, add named ones). New named CHECK `(track = 'SERVICES') = (kind = 'SERVICE')`
  (the V1 pair rule for `AIRCRAFT` stays as it is). Insert 24 `SRV-*` items and `GEN-FLEET-1..3` plus
  their prerequisites. Existing rows and every player table untouched.
- Domain: `Track.SERVICES`; `ResearchKind.SERVICE`, `ResearchKind.FLEET`; `countsForLevel` excludes
  `FLEET` (like `BONUS`); `ResearchItem` invariant: exactly the `SERVICES` track has `SERVICE` items, and
  `FLEET` items are on `GENERAL`. `EffectKind.SERVICE_UNLOCK` (ref, no value) and
  `EffectKind.PURCHASE_DISCOUNT_CAP_BP` (no ref, value, a total: largest value among DONE items).
  `ResearchTotals` gains `purchaseDiscountCapBp` (0 = none; the base 600 is fleet's rule, not research's).
- Payload `ResearchCompletedPayloadV1` unchanged in shape (track and kind are strings); only the
  Javadoc and ARCHITECTURE section 7 list the new values. Still v1.
- Web: no new endpoint; `GET /api/research` lists the new items (generic mapping), and `totals` gains
  `purchaseDiscountCapBp` (additive).
- Pacts: provider methods `research.ResearchCompleted v1: service unlock` and
  `research.ResearchCompleted v1: purchase discount cap` in `ResearchMessagePactProviderTest`.

### Operations

- `V6__service_settings.sql`: `service_setting_history(player_id, service_id, effective_from_game_day,
  setting, changed_at_game)` PK `(player_id, service_id, effective_from_game_day)`, CHECK setting in
  −2..2; `service_unlock(player_id, service_id, side, research_id, completed_at)` PK
  `(player_id, service_id, side)`, CHECK side in `PREMIUM | BUDGET`.
- Domain: `ServiceId` (enum, catalogue order), `ServiceGroup`, `ServiceSide`, `PassengerService`
  (one catalogue row), `ServiceCatalogue` (the constant of S-a), `ServiceSettings` (the twelve settings
  of a day: `points()` = `S[c]`, `costPerPassenger()`), `ServiceSettingChange` (one history row; `decide`
  with the next-day rule, the per-service cooldown and the unlock check), exceptions
  `UnknownServiceException` (404), `InvalidServiceSettingException` (400), `ServiceSettingLockedException`
  (409), `ServiceChangeCooldownException` (409, `changeableAt`).
- **The settings aggregate** is one service of one player: its history rows
  (`ServiceSettingChange`), the newest row deciding the cooldown, like `SpendingChange` (ADR 0031). The
  cooldown is per service (S-b: "a service can be changed once per game day"), so two different
  services can change on the same game day.
- `CharacteristicsRule.compute(flights, level, allocated, services)`: every value `formula + A[c] + S[c]`,
  `SAFETY = 500 + S[SAFETY]`, `A[SAFETY]` ignored; no flight: `500 + A[c] + S[c]`. The old 3-argument
  method stays (services all 0).
- `DayEffects` gains `servicesCostPerPassenger` (long, may be negative; old constructor keeps arity,
  value 0). `RouteDayCalculator`: a line's exact costs = (flying + handling) × spending multiplier +
  passengers × servicesCostPerPassenger, floored at 0 before the one rounding; aircraft shares the same
  per share, floored at 0. Settlement, market view and estimates all go through it.
- `DayCharacteristics` reads the day's settings (`ServiceSettingsRepository.settingsOn(player, day)`: per
  service the newest row with `effectiveFrom <= day`, else 0) and passes `S[c]` and the cost.
- Listener: `ResearchEventsListener` already consumes `ResearchCompleted` (study discounts); a new use
  case `ReplicateServiceUnlocksUseCase` is called in the same inbox transaction for `SERVICE_UNLOCK`
  effects: `INSERT … ON CONFLICT DO NOTHING`; an unknown service id or side is ignored and logged.
- HTTP: `ServicesController` (`GET /api/operations/services`, `GET /api/operations/services/catalogue`,
  `PUT /api/operations/services/{serviceId}`); `GET /api/operations/characteristics` gains per
  characteristic `services`.

### Lock orders (R4)

| Use case | Locks, in order |
|---|---|
| change a service setting (`PUT`) | newest `service_setting_history` row of (player, service) `PESSIMISTIC_WRITE`; with no row, advisory xact `operations.service:<playerId>:<serviceId>` and a re-read; plain read of `service_unlock` (unlocks only grow); insert (PK backstop). One aggregate, one row lock. |
| replicate `SERVICE_UNLOCK` | inbox insert → study discount upsert (existing) → `INSERT … ON CONFLICT (player_id, service_id, side) DO NOTHING` (no row lock: rows are never updated) |
| settlement, `GET` services, characteristics, market views | plain reads (no locks) |

### ADR 0019 rows

- `ServiceSettingPersistenceAdapter.findNewestForUpdate`, `lockFirstChange` (advisory xact
  `operations.service:<playerId>:<serviceId>`).
- `ServiceUnlockSpringDataRepository.insertIfAbsent` (`ON CONFLICT DO NOTHING`).
- No new job, no new lease.

## 2. Decisions

(numbered as they are taken)
1. **`GEN-FLEET-*` level rule.** The brief gives each item's level and "each requiring the previous one"; the
   items also carry the level rule of their level like every general item (level n: general level n−1 with 3
   items done): `GEN-FLEET-1` {1, 3}, `GEN-FLEET-2` {2, 3} + `GEN-FLEET-1`, `GEN-FLEET-3` {3, 3} + `GEN-FLEET-2`.
   Sort orders 206 / 306 / 406 (after each level's bonus; `sort_order` is unique and the bonus already has
   x05).
2. **Research ids with underscores.** `SRV-<SERVICE_ID>-<SIDE>` with the brief's service ids
   (`SEAT_PITCH`, `CREW_RATIO`, `RAIL_LINKS`, `SAFETY_AUDITS`) needs `_`: `ResearchId` accepts
   `[A-Z0-9][A-Z0-9_-]{0,39}` (was without `_`). `research_id` is `VARCHAR(40)`; the longest id is 25.
3. **Names of the services items** (ours): `<label>: premium` / `<label>: budget` with the labels of S-a.
   Sort orders 701..724 in catalogue order, premium first.
4. **V2 constraint names.** V1's column CHECKs were unnamed, so PostgreSQL named them
   `research_item_track_check` and `research_item_kind_check`; V2 drops them by those names and adds named
   ones (`ck_research_item_track`, `ck_research_item_kind`), plus `ck_research_item_services_kind`
   (`(track = 'SERVICES') = (kind = 'SERVICE')`) and `ck_research_item_fleet_general`. Verified only by the
   Testcontainers test `ServicesTrackMigrationTest` (CI).
5. **`SERVICE_UNLOCK` ref validated in the domain** (`[A-Z][A-Z_]*:(PREMIUM|BUDGET)`), so a seed typo fails
   at startup rather than in operations.
6. **`PURCHASE_DISCOUNT_CAP_BP` is a total** (`EffectKind.isTotal`): the published value is the largest cap
   among the player's DONE items, as the brief says ("the player's new total cap"). `ResearchTotals` and
   `GET /api/research` `totals` gain `purchaseDiscountCapBp` (additive, 0 = none done; the base 600 is
   fleet's rule and is not reported by research).
7. **Inbox key of the unlock replica.** `ResearchEventsListener` already handles `ResearchCompleted` for study
   discounts, which marks the event id in the inbox in its own transaction. The unlock replica is a second use
   case (one transaction, one thing: R4) with the inbox key `nameUUIDFromBytes("service-unlock:" + eventId)`, so
   an event with both kinds of effect (none today: each item has one effect) would still apply both once.
8. **`service_unlock` rows are not locked.** They are inserted with `ON CONFLICT DO NOTHING` and never updated;
   the change use case reads them without a lock (a side only ever becomes unlocked). Same reasoning as the
   study discounts read by a study request (ADR 0019 row of round 8).
9. **Per-service cooldown and history.** S-b says "a service can be changed once per game day": the history
   row, the cooldown and the first-insert advisory lock are per (player, service). `service_id` in the history
   has a CHECK on the twelve ids (the catalogue is a constant, so no FK); `service_unlock.service_id` has none,
   because the listener filters unknown ids before insert and a future id must not break the replica.
10. **Services cost on a line.** `RouteDayCalculator`: costs = (flying + handling) × spending multiplier +
    passengers (both legs) × `servicesCostPerPassenger`, floored at 0, then the one rounding. The spending
    multiplier does not scale the services cost (it is a per-passenger amount of its own). The same per
    aircraft share. The market view and the estimates therefore show the services cost too.
11. **`A[SAFETY]` ignored** inside `CharacteristicsRule` (was implicit: the no-flight branch skipped SAFETY);
    now `SAFETY = 500 + S[SAFETY]` in both branches, still clamped 0..1000.
12. **`services` in `GET /api/operations/characteristics`** is one top-level map keyed by characteristic (all
    six, signed), next to `values` and `researchPoints`: "per characteristic an additive `services`" read as the
    map form `values` already uses.
13. **`PUT` body parsing.** The body is read as JSON (`JsonNode`): `setting` must be a JSON integer (`1`; not
    `"1"`, `1.5`, `null` or missing) in −2..2, else `operations.invalid_setting`. An unparseable body stays the
    existing `400 request.invalid`. An unknown service is checked first (404 before 400).
14. **Cooldown property** `app.operations.service-change-cooldown` (default `P1D`, game time), separate from the
    spending one; set in `application.yml`.
15. **Before the clock starts** `GET /api/operations/services` uses the epoch game instant (as the spending level
    does): `gameDay` null, settings in force on the epoch day; a change then applies from the day after the epoch
    day.
16. **Tests run locally** domain `ServicesTest` (25), application `ServicesUseCasesTest` (6) with the fakes,
    `ServicesControllerTest` (8), the characteristics `services` map in `OperationsControllerTest`. Written for CI
    only (Testcontainers): `ServiceSettingsMigrationTest` (V5 → V6 on existing rows, constraints, the `DISTINCT ON`
    query) and `ServicesIntegrationTest` (the brief's e2e sequence over HTTP, the real `SERVICE_UNLOCK` payload over
    Kafka replicated once, two concurrent first changes → one row).
17. **Docs** ADR 0038; ARCHITECTURE.md section 3 (Operations, Research rows) and section 7 (`ResearchCompleted`
    catalogue row, operations consumer row); ADR 0019 rows for the service settings lock and the unlock replica;
    feature inventory rows 16, 35 and 44. Section 7 now says consumers must accept unknown `track` values.
