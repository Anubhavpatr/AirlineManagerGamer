# DONE: services (round 11, Agent 1, branch `feature/services`)

Contract: `docs/next/round-11-brief.md` PART 1 and the research items of PART 2 F-a. Decisions:
`docs/decisions/agent-services.md` (plan, D1–D17). ADR: [0038](../adr/0038-services.md). Not pushed.

## What was built

**research-service**
- `V2__services_track_and_fleet_purchasing.sql`: widened `track`/`kind` checks (track `SERVICES`, kinds `SERVICE`,
  `FLEET`), 24 `SRV-<ID>-PREMIUM|BUDGET` items (effect `SERVICE_UNLOCK`, ref `<ID>:<SIDE>`; GROUND and CABIN level 1,
  PARTNERS level 2), `GEN-FLEET-1..3` (effect `PURCHASE_DISCOUNT_CAP_BP`, totals 800/1000/1200, a chain).
- Domain: `Track.SERVICES`, `ResearchKind.SERVICE`/`FLEET` (neither counts for the level rule), the two effect kinds,
  ref validation, `ResearchTotals.purchaseDiscountCapBp`, research ids may contain `_`.
- `GET /api/research` lists the new items and `totals.purchaseDiscountCapBp` (additive).

**operations-service**
- `V6__service_settings.sql`: `service_setting_history`, `service_unlock`.
- Domain: `ServiceCatalogue` (S-a, a constant), `ServiceSettings` (`S[c]`, cost per passenger), `ServiceSettingChange`
  (range → locked → cooldown; next game day), `CharacteristicsRule` = formula + A + S (SAFETY = 500 + S), the line
  cost `floorAtZero(total × multiplier + passengers × svc)` in `RouteDayCalculator` (settlement, market view, estimates).
- Use cases: `ChangeServiceSettingService` (newest row `FOR UPDATE`, else advisory `operations.service:<p>:<s>`),
  `GetServicesService`, `ReplicateServiceUnlocksService` (own inbox key), `DayCharacteristics` reads the services
  in force on the day.
- Kafka: `ResearchEventsListener` replicates `SERVICE_UNLOCK` (then the study discounts as before).
- HTTP: `GET /api/operations/services`, `GET /api/operations/services/catalogue`,
  `PUT /api/operations/services/{serviceId}` with `operations.unknown_service` (404), `operations.invalid_setting`
  (400), `operations.setting_locked` (409), `operations.service_change_cooldown` (409 + `changeableAt`);
  `GET /api/operations/characteristics` gains `services`. Shapes in `READY-services-api.md`.
- Config: `app.operations.service-change-cooldown: P1D`.

**Docs**: ADR 0038; ARCHITECTURE.md section 3 (Operations, Research) and section 7 (`ResearchCompleted` row,
operations consumer row); ADR 0019 rows (service settings lock, unlock replica); feature inventory rows 16, 35, 44;
`READY-research.md`, `READY-services-api.md`.

## Pact pairs

| Consumer ← provider | Description / states | Where |
|---|---|---|
| operations ← research | `research.ResearchCompleted v1: service unlock` | consumer `ResearchEventsPactTest` (file `contracts/pacts/operations-service-research-service.json` regenerated); provider method in `ResearchMessagePactProviderTest`, verified locally |
| fleet ← research | `research.ResearchCompleted v1: purchase discount cap` | provider method in `ResearchMessagePactProviderTest`; the consumer and its pact file belong to the fleet agent, so it verifies once that file is merged |
| web ← operations | states `"… has default services"`, `"… has services with a pending change"`, `"… has the LOUNGES premium setting unlocked"`, `"… changed LOUNGES today"` | `WebHttpPactProviderTest`; the interactions and `contracts/pacts/web-*.json` belong to the frontend agent |

`pactConsumerTests` was run twice; the second run changed nothing.

## Checks run here

- `./gradlew :services:operations-service:build :services:research-service:build`: PASS (unit, web slice, ArchUnit,
  Pact provider tests). New: `ServicesTest` (25), `ServicesUseCasesTest` (6), `ServicesControllerTest` (8), the
  `services` map in `OperationsControllerTest`, `ServicesAndFleetResearchTest`, the research flow, seed and controller
  additions.
- `./gradlew pactConsumerTests`: PASS, idempotent.

## Needs CI (Docker; written, not run here)

- research `ServicesTrackMigrationTest` (V1 → V2 on existing rows, the checks, 57 items).
- operations `ServiceSettingsMigrationTest` (V5 → V6 on existing rows, constraints, the `DISTINCT ON` query).
- operations `ServicesIntegrationTest` (the brief's e2e sequence over HTTP, the real `SERVICE_UNLOCK` payload over
  Kafka replicated once, two concurrent first changes → one row).
- The web ← operations pact verification with the frontend agent's interactions, and fleet ← research with the
  fleet agent's consumer pact, after the merge.

## Deviations, with reasons

- `ResearchId` pattern widened to allow `_` (`SRV-SEAT_PITCH-PREMIUM`, `SRV-RAIL_LINKS-…`, `SRV-CREW_RATIO-…`,
  `SRV-SAFETY_AUDITS-…`): the brief's ids require it; the change is additive.
- The `SERVICE_UNLOCK` replica uses a name-based inbox key (`service-unlock:<eventId>`) rather than the event id, so
  that the study-discount use case on the same event keeps its own inbox row (two transactions, one event).
- The services catalogue is a domain constant, not a table: there is nothing to migrate and the API serves it
  (ADR 0038).
- ADR 0038 refers to ADR 0039 (fleet) by number only, without a link, because that file is on the fleet branch.
