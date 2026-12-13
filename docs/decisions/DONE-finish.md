# DONE: round 8 finisher

Branch `feature/round8-finish` (from `main` at `9331e46`), **not pushed**. Contract:
`docs/next/round-8-research-loans-brief.md` (frozen). Decisions: `docs/decisions/agent-finish.md`.

**Not verified against Postgres or Kafka here:** no Docker, docker compose or Testcontainers was run,
as instructed. The integration tests are written and compile; CI must run them (list below).

Fast checks run and green (unit, web-slice, ArchUnit, rule tests):
`./gradlew :services:research-service:build :services:fleet-service:build :services:operations-service:build :services:wallet-service:build :services:gateway-service:build`.

## Commits

| Commit | What |
|---|---|
| `ef201df` | Step 1 gap analysis |
| `6b9da89` | research-service tests (web slice, outbox JSON, listeners, Testcontainers) |
| `b7d2787` | research-service wiring (compose, gateway, CI image, local scripts, `.env.example`, README) |
| `b5e69f2` | fleet: V7, research listener, `fleet.model_locked`, catalogue `locked` / `unlockResearchId` |
| `7a0e832` | operations: V2, research listener, discounted fee, `baseCost` / `discountPercent` |
| `6e30cc2` | wallet: cash-flow categories `loans` and `research` |
| `d8c1938` | ADR 0026, ADR 0028, ARCHITECTURE.md, ADR 0019, ADR 0025 amendment, decisions |
| this one | DONE files |

## Gap table: what was fixed

| Gap (Step 1) | Fixed | How |
|---|---|---|
| (a) research web-slice test | yes | `ResearchControllerTest`, 14 tests |
| (a) research outbox JSON contract | yes | `OutboxDomainEventPublisherTest`; the JSON is reused by every consumer's contract test |
| (a) research listener tests | yes | `ListenersTest` (tolerant payloads, DLT for bad envelopes) |
| (a) research Testcontainers (jobs act once, sagas) | written, **CI must run** | `ResearchIntegrationTest` |
| (a) research code defects | none found | its existing unit, ArchUnit and seed tests passed as merged |
| (b) compose, gateway (ymls + Java), CI image matrix, scripts, `.env.example`, README | yes | gateway build green (`ProxyControllerTest` covers `/api/research/**`) |
| (d) fleet V7, listener, order guard, catalogue fields | yes | unit, application, web-slice and contract tests green |
| (d) operations V2, listener, discounted fee, response fields | yes | domain, application, web-slice and contract tests green |
| (d) wallet `loans` / `research` categories | yes | category, summary and controller tests green |
| (d) consumer contract tests with the real `ResearchCompleted` JSON | yes | fleet and operations `ResearchEventsListenerTest` (several effects, unknown kind, no / absent / null effects, `null` entry, odd values) |
| (f) ADR 0026, ADR 0028 | yes | (source) / (ours) marked |
| (f) ARCHITECTURE sections 3 and 7 | yes | Research row; fleet and operations consume `ResearchCompleted`; topic, catalogue and consumer rows |
| (f) ADR 0019 jobs and inventory | yes | three research jobs, nine research sites, fleet and operations sites |
| (f) `DONE-research.md`, `DONE-banking.md` | yes | this commit |

## Not done, and why

- **Nothing in the brief is left open.** Out of scope by the brief and the finisher rules: no
  frontend change (section D was already complete, `DONE-resui.md`), `docker-compose-small.yml`
  untouched (banking is not in it either), no push.
- **Contract deviations (small, logged):** per-kind `completed_at` columns in
  `player_study_discount` (decision 7); `loan.refund` and `research.refund` in their own categories,
  not `refunds` (decision 12, per the finisher prompt); research purchase request id per attempt
  (agent-research decision 1, kept).

## Needs CI (Testcontainers, `./gradlew integrationTest`)

| Service | Test | Checks |
|---|---|---|
| research | `ResearchIntegrationTest` | purchase saga; two parallel completions → one applied; rejected debit then a new attempt; `research.busy`; late debit refunded (`research.refund`); two budget workers credit once; Lab saga, `research.lab_limit`, foreign 404 |
| fleet | `FleetServiceIntegrationTest.aResearchUnlockLetsThePlayerOrderAGatedModel` | real `ResearchCompleted` → `player_unlocked_model` → 409 before, 202 after |
| fleet | `ModelUnlockMigrationTest` | V7 on seeded data: gates, open models, owned aircraft untouched, PK, FK, `ON CONFLICT` |
| operations | `StudyDiscountsIntegrationTest` | real payload → discount row; audit and simulation debited at the discounted fee; late payment refunded at it; older total ignored; other player pays full |
| operations | `StudyDiscountMigrationTest` | V2 on seeded studies: `base_cost = cost`, `discount_percent = 0`, checks, PK, `ON CONFLICT` |
| wallet | `CashFlowIntegrationTest.loanAndResearchMovementsHaveTheirOwnCategories` (and the 9-category summary) | categories end to end, both currencies |

Also worth a CI glance: the e2e stack now starts `research-service` (compose `depends_on` on the
gateway), so the compose job proves the wiring.
