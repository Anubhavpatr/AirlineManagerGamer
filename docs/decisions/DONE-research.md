# DONE: research (round 8), what is on main per service

Contract: `docs/next/round-8-research-loans-brief.md` sections A and C. ADRs:
[0026](../adr/0026-research-context.md) (context), [0028](../adr/0028-research-upstream-unlocks-and-discounts.md)
(upstream effects), [0029](../adr/0029-frontend-research-and-bank.md) (frontend). Decisions:
`agent-research.md`, `agent-finish.md`, `DONE-resui.md`.

| Service | What it does for research |
|---|---|
| research-service (port 8090, schema `research`, `V1__create_research.sql`) | Tree seeded as data (21 general items, nine `AIR-<modelId>`); purchase saga in R$ with payment timeout and refund; real-time durations (`RESEARCH_DURATION_DIVISOR` for CI); daily R$ budget job; Lab conversion saga (R$ → CASH, daily rate, one per game day); publishes `ResearchStarted` and `ResearchCompleted` on `research.research.events.v1`; consumes `PlayerCreated`, `GameWorldStarted`, wallet answers; jobs `research.budget`, `research.completion`, `research.payment-timeout` |
| gateway-service | `/api/research/**` → research-service (ymls and Java routes) |
| fleet-service (`V7`) | `AIRCRAFT_UNLOCK` → `player_unlocked_model`; ordering a gated model not unlocked is `409 fleet.model_locked` (with `unlockResearchId`); `/api/fleet/models` has `locked` and `unlockResearchId` |
| operations-service (`V2`) | `AUDIT_DISCOUNT_PERCENT` / `SIMULATION_DISCOUNT_PERCENT` → `player_study_discount`; study fee `floor(base × (100 − d) / 100)`, discounted cost debited and refunded; study responses have `baseCost`, `discountPercent` |
| banking-service | `BANK_UNLOCK` → `unlocked_bank` (see `DONE-banking.md`) |
| wallet-service | cash-flow category `research`: `research.budget`, `research.purchase`, `research.refund`, `lab.convert` |
| frontend | `/research` (tree, start dialog, countdown, Lab), locked models in the fleet catalogue, discounted study fees |
| compose, CI, scripts, `.env.example`, README | research-service wired like the other services |

Not yet consumed by anyone: `ResearchStarted`, `LAB_LEVEL` outside research, `CARGO_UNLOCKED`,
`CHARACTERISTIC_POINTS`. Deferred (ADR 0026): multiple-purchase discount, services and staff
research, cargo aircraft, bonus currency for the Lab.
