# ADR 0028: Research effects upstream (aircraft model unlocks, study discounts, cash-flow categories)

- Status: accepted
- Date: 2026-12-13
- Builds on: [ADR 0026](0026-research-context.md) (the `ResearchCompleted` event),
  [ADR 0011](0011-fleet-context.md) (fleet, aircraft catalogue),
  [ADR 0017](0017-operations-context.md) (market studies and their fee saga),
  [ADR 0025](0025-wallet-cash-flow.md) (cash-flow categories; amended here),
  [ADR 0019](0019-database-coordination-and-job-leases.md) (locking, no remote call in a transaction).
- Contract: `docs/next/round-8-research-loans-brief.md` section C (frozen).
- Decision log: `docs/decisions/agent-finish.md` (section C was left undone by the round 8 branches
  and was written by the finisher).

Every rule is marked **(source)** when the source game describes it and **(ours)** when it is our
design.

## Context

**(source)** Aircraft research unlocks aircraft models; general research lowers the fees of route
audits and simulations. Research-service publishes these effects on `research.ResearchCompleted`
(ADR 0026). Fleet, operations and the wallet's cash-flow report did not know about them.

## Decision

### 1. Fleet: gated aircraft models

- **(ours)** `V7__aircraft_model_unlock.sql`: `aircraft_model.unlock_research_id` (`AIR-<modelId>`
  for the nine gated models, NULL for KS-40, KS-70, AL-100) and the replica table
  `player_unlocked_model(player_id, model_id, research_id, unlocked_at)`, PK `(player_id, model_id)`,
  FK to `aircraft_model`.
- **(ours)** Listener `ResearchEventsListener` (group `fleet-service`) on `research.research.events.v1`:
  `AIRCRAFT_UNLOCK` effects → `UnlockModelsService` (inbox, `INSERT … ON CONFLICT DO NOTHING`).
  Unknown kinds, `null` entries, malformed refs, unknown models and models that are open anyway are
  ignored. An event without aircraft effects writes nothing (no inbox row either); `playerId` is
  required only when there is something to unlock (else the DLT).
- **(source)** A locked model cannot be ordered. **(ours)** `OrderAircraftService` checks
  `AircraftModel.requireUnlockedFor(unlocked)` inside the order transaction, from the local replica
  (plain read, no remote call): `409 fleet.model_locked`, ProblemDetail property `unlockResearchId`.
  Aircraft already owned are never touched.
- **(ours)** `GET /api/fleet/models` gains `locked` (for the calling player) and `unlockResearchId`
  (additive).

### 2. Operations: study fee discounts

- **(ours)** `V2__study_discounts.sql`: `player_study_discount(player_id PK, audit_percent,
  simulation_percent, audit_completed_at, simulation_completed_at, updated_at)` and on
  `market_study` the columns `base_cost` (backfilled with `cost`, `base_cost >= cost`) and
  `discount_percent` (0 for existing rows).
- **(ours)** Listener `ResearchEventsListener` (group `operations-service`): `AUDIT_DISCOUNT_PERCENT`
  and `SIMULATION_DISCOUNT_PERCENT` effects → `ApplyStudyDiscountsService` (inbox; row created with
  `ON CONFLICT DO NOTHING`, then `PESSIMISTIC_WRITE`). Per kind the larger total wins and an older
  `completedAt` is ignored; each kind has its own `completed_at`, so an older audit event never hides
  a newer simulation one and the result does not depend on delivery order. A missing or malformed
  `completedAt` falls back to the envelope's `occurredAt`.
- **(source)** Research lowers the study fees. **(ours)** `fee = floor(baseFee × (100 − discount) /
  100)`, base fees unchanged (audit `10,000 × trafficStars`, simulation 5,000). The discount is read
  from the local row inside the study-request transaction and clamped to 0..90 % so a fee is never
  0 (the wallet refuses amounts ≤ 0). The stored `cost` is the discounted amount: it is what is
  debited and what a late payment refunds (`study.refund`).
- **(ours)** The `202` study answer and `GET /api/operations/studies/{id}` gain `baseCost` and
  `discountPercent` (additive). Operations has no separate quote endpoint; these two responses are
  the quote the frontend shows.

### 3. Wallet: cash-flow categories (amends ADR 0025)

| Category | Reasons |
|---|---|
| `loans` | `loan.disbursement`, `loan.installment`, `loan.repayment`, `loan.refund` |
| `research` | `research.budget`, `research.purchase`, `research.refund`, `lab.convert` |

- **(ours)** The two categories are declared just before `other`, so the earlier categories keep their
  positions in `byCategory`. `loan.refund` and `research.refund` are listed by exact code and so
  belong to their context, not to `refunds` (both reasons are new in round 8; no stored movement
  changes category). Every other `<x>.refund` is still `refunds`; unknown reasons stay `other`.

### Contract tests

Each consumer has a contract test with research-service's exact JSON (as pinned by its
`OutboxDomainEventPublisherTest`) plus several effects, an unknown kind, no effects, a `null` entry
and missing optional fields. Testcontainers tests (run by CI): fleet unlock then a real order;
operations discount from a real payload then a discounted debit and refund; V7 and V2 on seeded
data; wallet categories end to end.

## Consequences

- An unlock or discount lags its research by the relay plus the consumer (seconds). A player who
  orders a model in that window gets `fleet.model_locked` and can retry.
- Discounts never go down: a smaller or older total is ignored.
- Changing a gated model or a base fee is a migration or code change in fleet or operations; the
  research tree only names models by id.
