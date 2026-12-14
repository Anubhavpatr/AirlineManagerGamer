# READY: research (round 11, services agent)

Branch `feature/services`. The fleet agent can merge this branch now for the provider side of its
consumer pact `research.ResearchCompleted v1: purchase discount cap`.

## What is built

- **Migration** `services/research-service/src/main/resources/db/migration/V2__services_track_and_fleet_purchasing.sql`:
  - `track` CHECK widened to `GENERAL | AIRCRAFT | SERVICES`; `kind` CHECK gains `SERVICE` and `FLEET`;
    new CHECKs `(track = 'SERVICES') = (kind = 'SERVICE')` and `kind <> 'FLEET' OR track = 'GENERAL'`.
  - 24 items `SRV-<SERVICE_ID>-PREMIUM|BUDGET` (track `SERVICES`, kind `SERVICE`): `GROUND` and `CABIN`
    services level 1 (general level 1 with 2 done, 400,000 R$, 600 s), `PARTNERS` services level 2
    (general level 2 with 2 done, 1,200,000 R$, 1,800 s); effect `SERVICE_UNLOCK`, `ref`
    `<SERVICE_ID>:PREMIUM|BUDGET`, no value. No services bonus item.
  - `GEN-FLEET-1` (level 2, 800,000 R$, 900 s, cap 800 bp), `GEN-FLEET-2` (level 3, 2,400,000 R$, 2,700 s,
    1,000 bp, needs `GEN-FLEET-1`), `GEN-FLEET-3` (level 4, 6,000,000 R$, 7,200 s, 1,200 bp, needs
    `GEN-FLEET-2`); kind `FLEET`, track `GENERAL`, each also with its level's general rule ({n−1, 3});
    effect `PURCHASE_DISCOUNT_CAP_BP`, no ref, `value` = the player's new total cap (largest among DONE).
  - `FLEET` and `SERVICE` items do not count toward the general level rule and are no bonus prerequisite.
- **Domain:** `Track.SERVICES`, `ResearchKind.SERVICE` / `FLEET`, `EffectKind.SERVICE_UNLOCK` /
  `PURCHASE_DISCOUNT_CAP_BP` (a total), `ResearchTotals.purchaseDiscountCapBp`, research ids may contain `_`.
- **Event:** `research.ResearchCompleted` v1, additive only: `track` may be `SERVICES`; the two new effect kinds.
  Payload record unchanged (`ResearchCompletedPayloadV1`).
- **Web:** `GET /api/research` lists the 27 new items; `totals.purchaseDiscountCapBp` (additive, 0 = none).
- **Provider pact methods** in `services/research-service/src/test/java/com/airlinemanager/research/contract/pact/ResearchMessagePactProviderTest.java`:
  - `research.ResearchCompleted v1: service unlock` (`SRV-LOUNGES-PREMIUM`, track `SERVICES`, level 1,
    effect `{kind: SERVICE_UNLOCK, ref: "LOUNGES:PREMIUM", value: null}`);
  - `research.ResearchCompleted v1: purchase discount cap` (`GEN-FLEET-1`, track `GENERAL`, level 2,
    effect `{kind: PURCHASE_DISCOUNT_CAP_BP, ref: null, value: 800}`), player
    `11111111-2222-3333-4444-555555555555`, `completedAt` `2026-12-14T10:00:00.123456Z`.
- `./gradlew :services:research-service:build` passes locally (unit, ArchUnit, Pact provider).
  `ServicesTrackMigrationTest` (Testcontainers, V2 on an existing catalogue) runs in CI only.
