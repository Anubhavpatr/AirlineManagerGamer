# Airline Manager agent tasks, round 8: research, the Lab, bank loans, aircraft unlocks, cheaper studies

Base: `origin/main` = `7bb727a` (rounds 1 to 7 merged). The contract for this round is
`round-8-research-loans-brief.md` (delivered with this file). It comes from the Help Center pages for
general research, how research works, aircraft research, the multiple-purchase research, cargo
research, services, the Lab, bank loans and financial-markets loans (all read in depth on 2026-12-13;
the services and cargo pages give no numbers, so those parts are deferred and listed in the brief).

The progression work that Agent 5 wrote up as "round 8" (stars, characteristics, spending level,
ranking) moves to **round 9**: your research and loans come first, as you asked.

## What YOU do

0. Check GitHub Actions for your last push. Rounds 5 to 7 added many Testcontainers tests and an
   extended e2e. If something is red, paste the failing job's log to me first and I will write a
   one-agent fix prompt before this round.
1. Put the brief in the repo and move the old round 8 brief out of the way (PowerShell, one command
   per line):

```powershell
cd C:\Projects\JavaSpringLearning
git checkout main
git pull
git mv docs/next/round-8-brief.md docs/next/round-9-progression-brief.md
Copy-Item "$HOME\Downloads\round-8-research-loans-brief.md" docs\next\round-8-research-loans-brief.md
git add docs/next
git commit -m "docs: round 8 brief (research, banking, unlocks); progression brief moves to round 9"
```

2. Create four worktrees:

```powershell
git worktree add ..\AM-research -b feature/research-service
git worktree add ..\AM-banking -b feature/banking-service
git worktree add ..\AM-resupstream -b feature/research-upstream
git worktree add ..\AM-resui -b feature/research-ui
```

3. Open five terminals: `..\AM-research` (Agent 1), `..\AM-banking` (Agent 2), `..\AM-resupstream`
   (Agent 3), `..\AM-resui` (Agent 4), `C:\Projects\JavaSpringLearning` (Agent 5, integrator). Start each
   with `claude --dangerously-skip-permissions` (or `--permission-mode acceptEdits` with the allow-list)
   and paste its prompt.
4. When Agent 5 reports, read it, then `git push` yourself and watch GitHub Actions.
5. Clean up: `git worktree list`, `git worktree remove <path>` one per line, then
   `git branch --merged main` and `git branch -d` for the merged feature branches.

Local run after merging: `docker compose -f docker-compose-small.yml up -d`,
`.\scripts\local\start-all.ps1` (Agents 1 and 2 add their services), `npm run dev` in `frontend\web`.

## Rules inside every prompt

Never ask the user anything (yes to everything, every "(Recommended)" option, decisions in
`docs/decisions/agent-<name>.md`); never push or touch main; never edit an applied Flyway migration;
no Docker or Testcontainers locally (write the tests, CI runs them); builders build only what they
touch; Agent 5 builds nothing. Rules R1 to R4, job leases, outbox-only publishing, zod and React Query
are acceptance criteria (listed in the brief).

---

## Agent 1: research-service (branch `feature/research-service`, folder `..\AM-research`)

```text
You are Agent 1 of 5 on a Java 21 / Spring Boot / hexagonal / Gradle project (Airline Manager game). You work in this git worktree on branch feature/research-service. Read first: docs/next/round-8-research-loans-brief.md (the FROZEN contract: rules, "Migrations, ports, topics", section A in full, "Ownership and files", "Tests CI must run", "Out of scope"), ARCHITECTURE.md sections 3, 4, 5, 7, 9, 12, 13, ADR 0006, 0011, 0017, 0018, 0019, 0020, and the code you mirror: services/operations-service (settlement cursor job, study saga, payment timeout job, wallet answer handling by requestId, game clock cache, listeners with the inbox, ApiExceptionHandler, ArchitectureTest, NoRemoteCallInTransactionRulesTest, CoordinationSourceRulesTest), fleet-service (jobs, JobLeases, JobSchedules, KafkaConsumerConfig, KafkaTopicConfig), libs/outbox, libs/job-lease, wallet-service (requestId idempotency, RESEARCH_POINTS currency).

STANDING RULES. Never ask the user anything: answer yes to everything, take every (Recommended) option, and write each decision to docs/decisions/agent-research.md. Never push, never force-push, stay on this branch (never touch main), never edit an applied Flyway migration, never delete files you did not create, never change secrets. Do NOT run docker, docker compose or Testcontainers: write the integration tests, CI runs them. You write code, so run the fast checks: ./gradlew :services:research-service:build (unit and ArchUnit tests only; skip anything that needs Docker). PowerShell is the user's shell: ; or separate lines, never &&.

YOU OWN: services/research-service/** (new) with V1__create_research.sql (research_item reference data seeded exactly as the brief's tree: general levels 1 to 4 with BANK, LAB, TEAM, OFFICE, CARGO (level 1 only) and BONUS items, and one AIR-<modelId> item for each of the nine gated models with cost floor(price x 0.25), the duration by category, the prerequisites and chains of the brief; read the model prices from fleet-service V2 migration, read only); player research state, research_cursor, lab_conversion, game clock, outbox_event WITH the relay columns, processed_event, job_lease); your entries in settings.gradle.kts, docker-compose.yml (port 8090), the three gateway ymls (/api/research/** to 8090), ci.yml (build, integration, image matrix), scripts/local (start-all.ps1, status.ps1), .env.example (RESEARCH_DB_URL for schema research, application-local.yml reading it like the others), README port table; ADR 0026; ARCHITECTURE.md section 3 (context row, language) and section 7 (research rows); the ADR 0019 inventory and jobs rows for research; docs/decisions/agent-research.md and DONE-research.md. Do NOT touch banking, fleet, operations, wallet or the frontend (other agents). Agent 2 edits the same list files for banking: add only your own lines and keep the rest untouched.

STEPS
1. Plan in the decision log: the aggregates (PlayerResearch with its item states, LabConversion), lock order per use case, lock sites for the ADR 0019 inventory.
2. Skeleton per ARCHITECTURE.md section 12 (build file, Dockerfile, application.yml with the three DB timeouts and local/docker profiles, KafkaTopicConfig for research.research.events.v1, KafkaConsumerConfig with the 5-attempt backoff and DLT, ArchitectureTest, NoRemoteCallInTransactionRulesTest, CoordinationSourceRulesTest copied from operations-service).
3. Domain (pure Java, heavily unit tested): the tree and its prerequisite rules (level n+1 needs 3 non-bonus items of level n done; chains of one kind; bonus needs every other item of its level; aircraft chains and the general level requirement per category; one active research per player), effects per item with the totals semantics (audit 10/20/30/40, simulation 15/30/45/60), daily budget formula, Lab rate function (500 + hash(day) mod 501 per mille with a documented fixed hash), amount range, one conversion per game day, requestId derivation (UUID v5).
4. Application and adapters: listeners (PlayerCreated opens the profile and the cursor row under advisory xact lock research.cursor:<playerId>; GameWorldStarted stores the game clock in the database; wallet answers matched by requestId under PESSIMISTIC_WRITE, idempotent), the start-research saga (debit RESEARCH_POINTS, rejected debit returns the item to AVAILABLE, late debit refund research.refund), the Lab saga (debit R$ then credit CASH), completion publishes ResearchCompleted with the effects exactly as the brief (totals, unknown kinds allowed for consumers), ResearchStarted; REST API exactly as the brief table (JWT player only, foreign ids 404, the error codes).
5. Jobs research.budget, research.completion, research.payment-timeout exactly as the brief (JobLeases, JobSchedules.jitteredInitialDelay, SKIP LOCKED <= 25, one mini transaction per row, 7-day catch-up cap, release in finally, no remote call, no bare @Scheduled). Real-time durations (not game time).
6. Wiring and docs as listed under YOU OWN; ADR 0026 (language, tree table, formulas with the (source)/(ours) marking, deferred list).
7. Tests per the brief (write all, run the Docker-free ones), including a contract test of ResearchCompleted JSON with several effects and with an unknown kind, and the Testcontainers job-exactly-once tests.
8. Run the fast checks and fix failures. LAST commit: docs/decisions/DONE-research.md (what was built, what needs CI, any contract deviation with the reason). Small conventional commits. Do not push.
```

---

## Agent 2: banking-service (branch `feature/banking-service`, folder `..\AM-banking`)

```text
You are Agent 2 of 5 on a Java 21 / Spring Boot / hexagonal / Gradle project (Airline Manager game). You work in this git worktree on branch feature/banking-service. Read first: docs/next/round-8-research-loans-brief.md (the FROZEN contract: rules, "Migrations, ports, topics", section B in full, section A only for the ResearchCompleted event you consume, "Ownership and files", "Tests CI must run", "Out of scope"), ARCHITECTURE.md sections 3, 4, 5, 7, 9, 12, 13, ADR 0006, 0017, 0018, 0019, 0025, and the code you mirror: services/operations-service (settlement job, wallet saga by requestId, game clock cache, listeners with the inbox, ApiExceptionHandler, rule tests), fleet-service (jobs, JobLeases, JobSchedules, KafkaConsumerConfig), libs/outbox, libs/job-lease, wallet-service.

STANDING RULES. Never ask the user anything: answer yes to everything, take every (Recommended) option, and write each decision to docs/decisions/agent-banking.md. Never push, never force-push, stay on this branch (never touch main), never edit an applied Flyway migration, never delete files you did not create, never change secrets. Do NOT run docker, docker compose or Testcontainers: write the integration tests, CI runs them. You write code, so run the fast checks: ./gradlew :services:banking-service:build (unit and ArchUnit tests only; skip anything that needs Docker). PowerShell is the user's shell: ; or separate lines, never &&.

YOU OWN: services/banking-service/** (new) with V1__create_banking.sql (bank reference data seeded exactly as the brief's table, loan, installment, unlocked_bank replica, game clock, outbox_event WITH the relay columns, processed_event, job_lease); your entries in settings.gradle.kts, docker-compose.yml (port 8091), the three gateway ymls (/api/banking/** to 8091), ci.yml (build, integration, image matrix), scripts/local, .env.example (BANKING_DB_URL for schema banking, application-local.yml reading it), README port table; ADR 0027; ARCHITECTURE.md section 3 (context row, language) and section 7 (banking rows); the ADR 0019 inventory and jobs rows for banking; docs/decisions/agent-banking.md and DONE-banking.md. Do NOT touch research, fleet, operations, wallet or the frontend. Agent 1 edits the same list files for research: add only your own lines and keep the rest untouched.

STEPS
1. Plan in the decision log: aggregates (Loan with its installments and money requests), lock order (player advisory xact lock banking.player:<playerId> first for the limit check across banks, then the loan row), lock sites for the ADR 0019 inventory.
2. Skeleton per section 12 (build file, Dockerfile, application.yml with the three DB timeouts and profiles, KafkaTopicConfig for banking.loan.events.v1, KafkaConsumerConfig 5 attempts then DLT, ArchitectureTest and the two rule test classes copied from operations-service).
3. Domain (pure Java, heavily unit tested): the rate function (min + (max - min) x mean of hash(bank, d-1..d+1) scaled 0..1, basis points, documented fixed hash, 7-day history), term surcharge (20 bp per week beyond 4, capped at max + 400 bp), charges = floor(principal x rateBp x termWeeks / (10,000 x 52)), total, weeklyPayment = ceil(total / termWeeks), limits per bank (outstanding + principal <= max, minimum 10,000, allowed terms), partial repayment and weekly payment recalculation, repay-all, shorten without changing the rate (min 1 week left), missed installment (5 % penalty added to the remaining, retry next game day, 3 misses in a row default, no new loans while defaulted), the last installment pays the exact remainder; requestId derivation (UUID v5) exactly as the brief.
4. Application and adapters: listeners (ResearchCompleted BANK_UNLOCK effects fill unlocked_bank, tolerant of unknown kinds and absent fields; GameWorldStarted game clock in the database; wallet answers by requestId under PESSIMISTIC_WRITE, idempotent), the disbursement saga (credit CASH loan.disbursement, ACTIVE on the credited answer, first installment due one game week later, LoanDisbursed), installments and repayments through debit sagas, events exactly as the brief through DomainEventPublisher only; REST API exactly as the brief table (JWT player only, foreign ids 404, error codes, quote with no side effects).
5. Job banking.installments (JobLeases, JobSchedules.jitteredInitialDelay, due loans claimed FOR UPDATE SKIP LOCKED <= 25, one mini transaction per loan, bounded retries, release in finally) and a payment-timeout job for unanswered disbursements and debits (same pattern as the operations study timeout). No remote call, no bare @Scheduled. All loan time is game time through the stored game clock.
6. Wiring and docs as listed; ADR 0027 with the (source)/(ours) marking, the formulas, and the deferred list (financial-markets loans, structural-profit effect, market loans).
7. Tests per the brief (write all, run the Docker-free ones): quote arithmetic with rounding cases, rate bounds, 7-day history, term surcharge cap, repayment, shorten, penalty and default, limits, application tests with fakes for every saga step including a rejected debit and a late answer, a contract test of the consumed ResearchCompleted JSON (several effects, an unknown kind, no effects), Testcontainers: two installment-job instances charge each installment exactly once, sagas against a fake wallet.
8. Run the fast checks and fix failures. LAST commit: docs/decisions/DONE-banking.md (what was built, what needs CI, any contract deviation with the reason). Small conventional commits. Do not push.
```

---

## Agent 3: upstream changes (branch `feature/research-upstream`, folder `..\AM-resupstream`)

```text
You are Agent 3 of 5 on a Java 21 / Spring Boot / hexagonal / Gradle project (Airline Manager game). You work in this git worktree on branch feature/research-upstream. Read first: docs/next/round-8-research-loans-brief.md (the FROZEN contract: rules, section C in full, section A for the ResearchCompleted event and the model research ids, "Ownership and files", "Tests CI must run"), ARCHITECTURE.md sections 3, 5, 7, 13, ADR 0011, 0017, 0018, 0019, 0020, 0023, 0025, and the code you change: fleet-service (aircraft_model, OrderAircraftService and its transaction, the model catalogue API, consumers and KafkaConsumerConfig), operations-service (study fees, MarketStudy cost and refund, the study API and response records, listeners), wallet-service (the cash-flow category function and its tests).

STANDING RULES. Never ask the user anything: answer yes to everything, take every (Recommended) option, and write each decision to docs/decisions/agent-resupstream.md. Never push, never force-push, stay on this branch (never touch main), never edit an applied Flyway migration (add the two named in the brief), never delete files you did not create, never change secrets. Do NOT run docker, docker compose or Testcontainers: write the integration tests, CI runs them. You write code, so run the fast checks: ./gradlew :services:fleet-service:build :services:operations-service:build :services:wallet-service:build (unit and ArchUnit tests only; skip anything that needs Docker). PowerShell is the user's shell: ; or separate lines, never &&.

YOU OWN: fleet V7__aircraft_model_unlock.sql, the player_unlocked_model replica, its listener, the order guard and the catalogue fields; operations V2__study_discounts.sql, its listener and the fee change; the wallet category function and tests; ADR 0028; ARCHITECTURE.md section 7 rows for the changed consumers and the changed study/model responses; docs/decisions/agent-resupstream.md and DONE-resupstream.md. Do NOT touch research-service or banking-service, settings.gradle.kts, docker-compose.yml, the gateway, CI, scripts, libs, or the frontend.

STEPS
1. Plan in the decision log. Every change is additive and tolerant: old events and old rows keep working.
2. Fleet: V7 adds aircraft_model.unlock_research_id (AIR-<modelId> for AL-140, MR-170, MR-200, NS-230, NS-260, MR-300, AL-330, NS-400, MR-500; NULL for KS-40, KS-70, AL-100) and player_unlocked_model (PK player_id, model_id). A listener on research.research.events.v1 (topic and group config, inbox, DLT through the existing KafkaConsumerConfig) applies AIRCRAFT_UNLOCK effects with INSERT ... ON CONFLICT DO NOTHING, ignores unknown kinds, tolerates absent optional fields. The order use case refuses a gated model that is not unlocked with 409 fleet.model_locked, checked INSIDE the existing order transaction from the replica (R2: no remote call), and a model without unlock_research_id is always allowed. The model catalogue response gains locked and unlockResearchId (additive). Aircraft already owned are not affected.
3. Operations: V2 adds player_study_discount(player_id PK, audit_percent, simulation_percent, updated_at). A listener applies AUDIT_DISCOUNT_PERCENT and SIMULATION_DISCOUNT_PERCENT effects (values are totals; keep the larger total and ignore an event older than the stored updated_at), tolerant of unknown kinds. The study fee becomes floor(baseFee x (100 - discount) / 100) computed inside the study-request transaction from the local row (base fees unchanged), the stored cost is the discounted amount (refunds use the stored cost), and the study response and the study quote gain baseCost and discountPercent (additive, zero when none). A missing row means no discount.
4. Wallet: extend the cash-flow category function with loans (loan.disbursement, loan.installment, loan.repayment) and research (research.budget, research.purchase, research.refund, lab.convert); unknown reasons stay other; update the tests and the ADR 0025 category table by a short amendment note in your ADR 0028 (do not edit ADR 0025 itself unless it lists the categories; if it does, amend that table).
5. Contract tests: the consumer records and JSON parsing accept effects arrays with unknown kinds, missing optional fields and null values, using the exact JSON shape from the brief section A.
6. Tests per the brief (write all, run the Docker-free ones): fleet order guard (locked, unlocked, ungated), replica idempotency, catalogue fields; operations fee with 0/10/40 % audit and 0/15/60 % simulation, refund of a discounted study, older event ignored; wallet categories; Testcontainers: unlock listener then a real order, discount applied from a real ResearchCompleted payload, the V7 and V2 migrations on seeded data.
7. ADR 0028 and ARCHITECTURE.md section 7 rows. Run the fast checks and fix failures. LAST commit: docs/decisions/DONE-resupstream.md (what changed per service, what needs CI, any contract deviation with the reason). Small conventional commits. Do not push.
```

---

## Agent 4: frontend (branch `feature/research-ui`, folder `..\AM-resui`)

```text
You are Agent 4 of 5 on the React/Vite/TypeScript/Vitest frontend of the Airline Manager game. You work in this git worktree on branch feature/research-ui. Read first: docs/next/round-8-research-loans-brief.md (the FROZEN contract: the Frontend rules, section D in full, and the HTTP API tables of sections A and B (that is the API you build against), section C items 1 and 2 for the fleet model and study fields), ARCHITECTURE.md section 6, ADR 0013, 0022, 0024, and the frontend source under frontend/web/src (fleet and operations features, shared/http, queryClient, usePollUntilSettled, shared/testing/render.tsx, the Home page and its action dock, the wallet display).

STANDING RULES. Never ask the user anything: answer yes to everything, take every (Recommended) option, and write each decision to docs/decisions/agent-resui.md. Never push, never force-push, stay on this branch (never touch main), never delete files you did not create. Do NOT run docker. The backend is built by other agents in parallel and is not available: build against the API shapes in the brief and mock them in tests. You write code, so run in frontend/web: npm ci ; npm test ; npm run build (separate lines or ; in PowerShell, never &&).

YOU OWN: frontend/web only, ADR 0029, ARCHITECTURE.md section 6 only, docs/decisions/agent-resui.md and DONE-resui.md. Do not touch backend code, migrations, docker, CI, other ADRs or other ARCHITECTURE.md sections.

STEPS
1. Plan in the decision log. Rules: zod schema for every new or changed response with types via z.infer (additive fields .optional(), nullable where the brief says null so the app also works against a backend that does not send them yet), researchKeys and bankingKeys in one object each, mutations invalidate the right keys (research start: research and wallet; lab conversion: research and wallet; loan actions: loans, banks and wallet), polling only through usePollUntilSettled with a stop condition, rules in plain tested functions, tests through shared/testing/render.tsx, no hand-made fetch or poll code, keep the existing look.
2. /research: the tree grouped by track and level; per item the state (LOCKED, AVAILABLE, PAYMENT_PENDING, IN_PROGRESS, DONE), cost, duration, prerequisites by name, effects in words; start with a confirm dialog (it costs research dollars); the active research with a countdown to completesAt and polling until DONE; the daily budget, the lab level, the totals of audit and simulation discounts; a clear message for research.locked, research.busy, research.already_done. The status-to-label/colour rule, the prerequisite text and the effect wording are plain functions with boundary tests.
3. Lab (a section of /research): today's rate, min and max, the converted-today state, a form with the expected cash (computed by a plain function equal to floor(rp x ratePerMille / 1000)), poll the conversion until COMPLETED or CANCELLED, invalidate the wallet, map research.lab_limit and research.lab_amount_out_of_range.
4. /bank: banks with a rate gauge (current between min and max) and a 7-day sparkline, locked banks naming the research needed with a link to /research, a loan form (principal, term from the bank's terms, live quote from GET /api/banking/quote, debounced through React Query), the loan list with installments and statuses, partial repay, repay all, shorten (dialog with the new weekly payment shown by a plain function that matches the backend rule ceil(remaining / weeksLeft)), a warning banner for a defaulted loan; map the banking.* error codes; invalidate wallet and loans after each action.
5. Fleet catalogue: locked models show a lock icon and the research needed with a link; the order action is disabled with that reason; the server's fleet.model_locked is mapped to the same message. Operations studies: show baseCost struck through and the discounted cost with the percent when discountPercent > 0.
6. Routes registered for /research and /bank, links in the Home action dock. Accessibility: labelled inputs and buttons, keyboard operable.
7. Tests: schema tests with a valid and an invalid sample per response, the plain rules, the research and loan poll stop conditions (fake timers), the quote preview, the shorten preview, locked-model UI, discounted fee display, error mapping.
8. ARCHITECTURE.md section 6 and ADR 0029. Run npm ci ; npm test ; npm run build and fix failures. LAST commit: docs/decisions/DONE-resui.md (what changed, what depends on backend fields, anything not done and why). Small conventional commits. Do not push.
```

---

## Agent 5: integrator, REVIEW ONLY (folder `C:\Projects\JavaSpringLearning`, branch main)

```text
You are Agent 5 of 5, the integrator, reviewer and researcher for the Airline Manager project (Java 21 / Spring Boot / Gradle backend, React frontend). You work in the main checkout on branch main. You REVIEW and MERGE. You do NOT build: never run ./gradlew, gradle, npm install/ci/test/run build, docker or docker compose, and never run Testcontainers. GitHub Actions does all building and testing after the user pushes. Your tools are git, reading files, and small text edits for fixes.

STANDING RULES. Never ask the user anything: answer yes to everything, take every (Recommended) option, and write each decision to docs/decisions/agent-integrator.md (append a "Round 8" section; keep earlier rounds). Never push or force-push. Never edit an already-applied Flyway migration. Never delete files you did not create. Never change secrets. PowerShell is the user's shell: ; or separate lines, never &&.

Read first: docs/next/round-8-research-loans-brief.md (the FROZEN contract this round), ARCHITECTURE.md, ADR 0018, 0019.

STEP 1. WAIT FOR THE BUILDERS. Poll (sleep 240 between checks, up to 120 minutes) until all four exist, checking each with git show <branch>:docs/decisions/DONE-<name>.md :
 - feature/research-service: DONE-research.md
 - feature/banking-service: DONE-banking.md
 - feature/research-upstream: DONE-resupstream.md
 - feature/research-ui: DONE-resui.md
If one is still missing after 120 minutes, integrate the finished ones and say which is missing.

STEP 2. MERGE one branch at a time with git merge --no-ff in this order: feature/research-upstream, feature/research-service, feature/banking-service, feature/research-ui. Expected conflicts: settings.gradle.kts, docker-compose.yml, the three gateway ymls, ci.yml, scripts/local, .env.example, README (Agents 1 and 2 both add lines to the same lists: keep both sides), ARCHITECTURE.md and ADR 0019 tables (keep both sides), the frontend action dock and route table. Resolve without asking. Do not build: read the merged result twice.

STEP 3. CONTRACT CHECK by reading the merged code, line by line against the brief. Checklist with PASS / FAIL then fixed in docs/decisions/agent-integrator.md:
 a. Migrations and wiring: research V1, banking V1, fleet V7, operations V2 with exactly those numbers, no applied migration changed (git diff on old migration files empty), new V1s contain the relay columns, processed_event and job_lease; both services wired in settings.gradle.kts, docker-compose.yml (ports 8090 and 8091), the three gateway ymls, ci.yml (build, integration, image matrix), scripts/local, .env.example, README; DB timeouts in both application.yml; ArchitectureTest, NoRemoteCallInTransactionRulesTest, CoordinationSourceRulesTest exist in both services.
 b. Research seed: every item, cost, duration, prerequisite and effect in V1 matches the brief's tree (compare the SQL with the brief tables for the four general kinds x four levels, cargo, bonus, and the nine AIR-<modelId> items with cost floor(price x 0.25) using the real fleet prices, durations per category, chains WEST and EAST, general-level requirement for categories 8, 9, 10). Fleet V7's unlock_research_id values equal the research item ids exactly.
 c. ResearchCompleted: the producer payload record vs the consumers in banking, fleet and operations, field by field (names, types, effect kinds, totals semantics, tolerance of unknown kinds and nulls), topic and key, ARCHITECTURE.md section 7 rows for every new event and consumer.
 d. Research rules: budget formula and cursor job (7-day cap, requestId v5), one active research (partial unique index plus lock), start saga with rejected debit and late refund, real-time duration, completion job, Lab rate function, range, one conversion per game day, Lab saga order (debit R$ then credit CASH).
 e. Banking rules: bank table values, rate function, term surcharge and cap, charges and weekly payment rounding, limits, installment saga, missed-installment penalty and default after three, repay, repay-all, shorten, no new loans while defaulted, all time in game time; events match the brief payloads.
 f. Upstream: fleet order guard inside the order transaction from the replica (no remote call), fleet.model_locked 409, catalogue fields, aircraft already owned untouched; operations discount formula, stored discounted cost used for refunds, baseCost and discountPercent fields; wallet category mapping for the new reasons.
 g. HTTP APIs of research and banking vs the brief tables (paths, bodies, status codes, error codes, JWT player only, foreign ids 404); the frontend zod schemas vs the Java response records field by field (names, nullability, units such as basis points and per mille), fix whichever side deviates.
 h. Round 5 rules R1 to R4 on all new code (grep the round 8 diff: no synchronized, java.util.concurrent.locks, @Version, session advisory locks, KafkaTemplate or RestClient in application or web code, no remote call in a transactional class, no bare @Scheduled; events and wallet commands only through DomainEventPublisher); ADR 0019 inventory and jobs rows for every new lock site and job.
 i. Frontend: researchKeys and bankingKeys, zod for every response, usePollUntilSettled for research, lab and loans, plain tested rules, locked-model UI, discounted fee display, links and routes, tests on shared/testing/render.tsx.
 j. ADR numbers 0026, 0027, 0028, 0029 exist once each; the DONE files' "not verified locally" lists are carried into the report.
For every mismatch make the smallest possible fix as its own commit ("fix: ..."), by reading and editing text only, and read each fix twice because nothing is compiled. Anything bigger goes into the report.

STEP 4. HOUSEKEEPING. (1) Update the roadmap in ARCHITECTURE.md section 14 (round 8 done, round 9 next). (2) Update docs/next/round-9-progression-brief.md (the user already renamed it from round-8-brief.md): it is now round 9; ADR numbers 0026 to 0028 become 0030 to 0032; the operations migration V2__spending_level_and_round_trips.sql becomes V3 and check that no other number collides with what round 8 added (progression V1, home-view V9 are still free); the progression service keeps port 8089; add to its sources and rules that research bonus items grant characteristic points (ResearchCompleted CHARACTERISTIC_POINTS effects) which it consumes, and that loan installments (banking.loan.events.v1, weeklyPayment) are subtracted one seventh per day from the structural profit in Operations' result; re-verify its Help Center sources are still the working URL form and adjust nothing else. (3) Extend scripts/e2e-smoke.sh and the e2e job as the brief's e2e line says (a research with a few seconds' duration through CI settings, order the unlocked model, take a loan from MINIBANK and see the cash rise), with the compose and CI environment for both new services. (4) Write docs/next/round-10-brief.md for the remaining research and finance features, researched again in depth from the Help Center (services and their effects, staff, cargo, multiple-purchase discount, the Lab bonus currency, financial-markets loans and the C to AAA rating, the cash-flow forecast, crisis management), list the pages that failed to load, mark every rule "from the source" or "our design", keep R1 to R4, job leases, outbox-only publishing and the frontend rules as acceptance criteria, assign disjoint ownership for four agents, freeze migration numbers, ADR numbers (next free after 0032) and events.

STEP 5. REPORT (last message, short): what merged, checklist verdicts, fixes made, what CI must prove, anything the user must look at. Say clearly that nothing was built or tested locally. Do not push: the user pushes.
```
