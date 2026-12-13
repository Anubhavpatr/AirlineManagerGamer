# Finisher (round 8), decision log

Branch `feature/round8-finish`. Contract: `docs/next/round-8-research-loans-brief.md` (frozen).
Standing rule: no questions to the user; every choice is the recommended one and is written here.
Docker, docker compose and Testcontainers are not run here: integration tests are written and run by CI.

## Step 1. Gap analysis (merged `main` at `9331e46` against the brief)

Legend: **present** (matches the brief), **missing**, **wrong** (present but differs from the brief).

### (a) research-service against section A

| Item | Brief | State |
|---|---|---|
| V1 general seed: 21 items, costs, durations, chains, level rule `{n-1, 3}`, bonus needs every other item, `50 × n` points, discount totals 10/20/30/40 and 15/30/45/60, bank ids HARBOUR/NORTHLINE/SUMMIT/ATLAS | A, tree | present (checked line by line; `SeedMatchesBriefTest` also guards it) |
| V1 aircraft seed: nine `AIR-<modelId>`, cost `floor(price × 0.25)` of fleet V2 prices (900,000 / 1,200,000 / 1,475,000 / 1,800,000 / 2,375,000 / 3,250,000 / 4,125,000 / 5,250,000 / 7,250,000), durations by category, chains WEST and EAST, general level by category, effect `AIRCRAFT_UNLOCK <modelId>` | A, aircraft track | present (recomputed from `fleet V2`) |
| `outbox_event` with relay columns, `processed_event`, `job_lease` in V1 | Migrations | present |
| Jobs `research.budget` 30 s, `research.completion` 15 s, `research.payment-timeout` 15 s: lease, `SKIP LOCKED` ≤ 25, re-check, release in `finally`, `jitteredInitialDelay` | A, Jobs; Rules | present |
| Budget formula `200,000 + 100,000 × labLevel`, v5 `research:<playerId>:<gameDay>`, 7 days catch-up, cursor under advisory xact `research.cursor:<playerId>` | A, Money | present |
| Purchase saga, one active research (partial unique index + row lock), late debit refund `research.refund` | A, tree | present (request id per attempt: agent-research decision 1) |
| Lab: rate `500 + hash(d) mod 501`, min 100,000, max `1,000,000 × (1 + labLevel)`, one per game day, saga debit then CASH credit with v5 `lab:<id>:debit\|credit` | A, Lab | present |
| REST: `GET /api/research`, `GET /{id}`, `POST /{id}/start`, `GET /lab`, `POST /lab/conversions`, `GET /lab/conversions/{id}` | A, HTTP API | present |
| Error codes `research.not_found` 404, `research.locked` 409, `research.already_done` 409, `research.busy` 409, `research.lab_amount_out_of_range` 400, `research.lab_limit` 409 | A, HTTP API | present (mapped in `ApiExceptionHandler`) |
| `ResearchCompleted` v1 and `ResearchStarted` v1 payload records | A, Events | present |
| Listeners: `PlayerCreated`, `GameWorldStarted`, wallet answers by `requestId`; inbox; DLT config | A | present |
| ArchitectureTest, NoRemoteCallInTransactionRulesTest, CoordinationSourceRulesTest | Tests, ArchUnit | present |
| Dockerfile (port 8090), `application.yml` DB timeouts (`lock_timeout`, `statement_timeout`, `idle_in_transaction_session_timeout`) | Rules, ADR 0019 | present |
| `application-local.yml` reads `RESEARCH_DB_URL` | wiring | present |
| Web-slice test of the controller (status codes, error codes, 404 for foreign ids) | Definition of done | **missing** |
| Outbox mapping test with the exact `ResearchCompleted` / `ResearchStarted` / money JSON | Contract lesson | **missing** |
| Listener tests (tolerant payloads, DLT for bad envelopes) | Rules R3 | **missing** |
| Testcontainers: two job instances never act twice (completion, budget), sagas against a fake wallet | Tests CI must run | **missing** |

### (b) research-service wiring

| Item | State |
|---|---|
| `settings.gradle.kts` | present |
| `docker-compose.yml` service on 8090, env like banking-service, gateway `depends_on` | **missing** |
| Gateway ymls (`application.yml`, `-local`, `-docker`) `research-service-url` | **missing** |
| Gateway Java: `GatewayProperties.researchServiceUrl`, `WebClientConfig` route, `ProxyController` path, `ProxyControllerTest` | **missing** |
| `.github/workflows/ci.yml` image matrix line | **missing** (build and integrationTest jobs are module-agnostic, agent-banking decision 13) |
| `scripts/local/start-all.ps1`, `status.ps1` | **missing** |
| `.env.example` `RESEARCH_DB_URL` (schema `research`) and `APP_ROUTES_RESEARCHSERVICEURL` | **missing** |
| README ports table, service tree, gateway route list, schema list | **missing** |

### (c) banking-service against section B (quick check)

| Item | State |
|---|---|
| V1, five banks, rate function, quote, loan saga, installments, repayments, shorten, errors, events, jobs, wiring, ADR 0027, ARCHITECTURE and ADR 0019 rows, web/listener/integration tests | present |

### (d) upstream, section C

| Item | State |
|---|---|
| fleet `V7__aircraft_model_unlock.sql` (`unlock_research_id`, `player_unlocked_model`) | **missing** |
| fleet listener on `research.research.events.v1` (`AIRCRAFT_UNLOCK`, inbox, `ON CONFLICT DO NOTHING`) | **missing** |
| fleet order guard `409 fleet.model_locked` inside the order transaction | **missing** |
| fleet catalogue fields `locked`, `unlockResearchId` | **missing** |
| operations `V2__study_discounts.sql` (`player_study_discount`) | **missing** |
| operations listener (`AUDIT_DISCOUNT_PERCENT`, `SIMULATION_DISCOUNT_PERCENT`, keep larger, ignore older) | **missing** |
| operations discounted fee, stored cost discounted, `baseCost` and `discountPercent` in study response and quote | **missing** |
| wallet `CashFlowCategory` `LOANS` and `RESEARCH` | **missing** |
| contract tests for both consumers with the real `ResearchCompleted` JSON | **missing** |

### (e) frontend against section D (quick check)

| Item | State |
|---|---|
| `/research` (tree, start dialog, countdown, Lab), `/bank` (gauge, sparkline, loan form, quote, repay, shorten), zod schemas, `researchKeys` / `bankingKeys`, locked model UI, discounted fee display, dock links, tests | present (ADR 0029, `DONE-resui.md`) |

### (f) docs

| Item | State |
|---|---|
| ADR 0026 research context | **missing** |
| ADR 0028 upstream unlocks and discounts | **missing** (ADR 0027 and agent-banking.md link to it) |
| ARCHITECTURE.md section 3 row for Research | **missing** |
| ARCHITECTURE.md section 7 rows for research topic, events, catalogue, consumers; fleet and operations as consumers | **missing** |
| ADR 0019 inventory and jobs rows for research | **missing** |
| `DONE-research.md`, `DONE-banking.md` | **missing** |

## Step 2. Decisions

Every choice is the recommended one; none needed the user.

### Research-service (gaps 1 and 2)

1. **No code defects found** in research-service: its unit, ArchUnit and rule tests passed as merged.
   The gaps were tests only. Added: `ResearchControllerTest` (web slice: frozen shapes, every error
   code, 503 with `Retry-After`, foreign and malformed ids 404), `OutboxDomainEventPublisherTest`
   (exact JSON of `ResearchCompleted`, `ResearchStarted` and the money commands; this JSON is copied
   into every consumer's contract test), `ListenersTest` and `ResearchIntegrationTest`
   (Testcontainers, CI only: purchase saga, two parallel completions apply once, a rejected debit then
   a new attempt id, `research.busy`, late debit refunded, two budget workers credit once, Lab saga).
2. **Wiring** follows banking line by line: compose service on 8090 with the same env plus
   `RESEARCH_DURATION_DIVISOR` (default 1), gateway (Java routes and the three ymls), CI image matrix,
   `scripts/local`, `.env.example`, README. `docker-compose-small.yml` is not touched: banking is not
   in it either, and it is the small stack by design.

### Fleet (section C.1)

3. `fleet.model_locked` is a 409 ProblemDetail with the extra property `unlockResearchId`, so the UI
   can link to the research without a second call.
4. The listener writes nothing (not even an inbox row) when an event has no `AIRCRAFT_UNLOCK` effect;
   `playerId` is required (else DLT) only when there is something to unlock. Unknown kinds, `null`
   entries, malformed refs, unknown models and models that are open anyway are ignored.
5. The order guard reads `player_unlocked_model` with a plain read: an unlock is never taken back,
   so no lock is needed; the guard is inside the order transaction (no remote call).
6. `GetModelsQuery.listModels` now takes the player, so `locked` is per player.
   `player_unlocked_model` keeps `research_id` and `unlocked_at` for support and has an FK to
   `aircraft_model`. The research topic's DLT is declared like the other consumed topics.

### Operations (section C.2)

7. **Per-kind `completed_at`** in `player_study_discount` (`audit_completed_at`,
   `simulation_completed_at`) in addition to the brief's `updated_at`: with a single timestamp an
   older audit event arriving after a newer simulation event would be wrongly ignored. With "larger
   total wins" per kind the result is order independent.
8. A missing or malformed `completedAt` falls back to the envelope's `occurredAt` (tolerant reader).
9. The discount is clamped to 0..90 %: the wallet refuses amounts ≤ 0, so a fee must stay positive.
   The research tree's maxima are 40 % and 60 %, so the clamp never bites today.
10. **No quote endpoint exists** in operations; the brief's "response and quote" are the `202` study
    answer and `GET /api/operations/studies/{id}`, both gaining `baseCost` and `discountPercent`.
11. `market_study.base_cost` is backfilled with `cost` (check `base_cost >= cost`),
    `discount_percent` defaults to 0, so old studies read as undiscounted.

### Wallet (section C.3)

12. **`loan.refund` → `loans` and `research.refund` → `research`**, as the finisher prompt says. This
    overrides the "`*.refund` is `refunds`" suffix rule for these two codes only, and
    `agent-banking.md` decision 7 (which expected `loan.refund` under `refunds`). Both reasons are
    new in round 8, so no stored movement changes category. Every other `<x>.refund` stays `refunds`.
13. The two categories are declared just before `other`, so existing categories keep their index in
    `byCategory` (the frontend and tests that index by position keep working).

### Docs (gap 4)

14. ADR 0026 (`0026-research-context.md`) and ADR 0028
    (`0028-research-upstream-unlocks-and-discounts.md`, the name agent-banking already links to), each
    rule marked (source) or (ours). ADR 0025's category table is amended to point at ADR 0028.
15. ARCHITECTURE.md: section 3 Research row and the fleet and operations `Consumes` columns; section 7
    topic, event catalogue rows and consumer rows for research, fleet and operations. ADR 0019: three
    research job rows, research lock sites (from `agent-research.md`), and the new fleet and
    operations sites.
