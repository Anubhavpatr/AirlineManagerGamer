# Brief: round 8 (phase 9): research and development, the Lab, bank loans, aircraft unlocks, cheaper studies

> Status: **brief, not implemented.** Frozen contract for round 8. Copy to
> `docs/next/round-8-research-loans-brief.md`. The existing `docs/next/round-8-brief.md`
> (stars, characteristics, spending level, ranking) is **moved to round 9** (see "Renumbering").
> Read `ARCHITECTURE.md` (sections 3, 5, 6, 7, 12, 13), ADR 0006 (wallet), 0011 and 0020 (fleet),
> 0017 and 0023 (operations), 0018 and 0019 (outbox, coordination), 0025 (cash flow).
> ADR numbers: **0026** research (Agent 1), **0027** banking and **0028** upstream changes
> (Agent 2), **0029** frontend (Agent 3).

## Why

Cash is now earned every game day, but there is nothing to grow into. Round 8 adds the long-term
loop: a daily research budget, a research tree that unlocks new aircraft, banks and cheaper route
studies, a Lab that turns spare research dollars into cash, and bank loans that bring money forward.

## Sources

Playrion's *Airlines Manager* Help Center (English), read in depth on 2026-12-13 at
`https://help.airlines-manager.com/knowledge-base/<slug>/?lang=en`. All text below is in our own
words; every number is our own design. Pages and what we took from them:

| Page | What we took (our words) |
|---|---|
| `rd-what-is-the-general-research-used-for` | General R&D has levels. Its researches: a bank (first level unlocks one), the laboratory (each level raises the daily research budget), marketing teams (each level allows bigger teams and cheaper audits, external and internal), marketing offices (each level cheaper price simulations), staff perks. The first level also unlocks the cargo option. No costs, durations, numbers. |
| `rd-how-does-research-work` | Research is paid in research dollars (R$). The first general level is open from the start; a higher level needs several researches from open levels; locked ones show their prerequisites. Each level ends with a bonus research that needs every other research of the level done. The R$ rate to dollars changes daily and general research can raise the amount convertible. A starter bank is free, other banks must be unlocked. Tabs: General, Services, Aircraft, Cargo. No durations, queue rules or costs. |
| `rd-how-to-unlock-new-aircraft` | An aircraft research unlocks models for the catalogue so they can be bought and assigned. Two levels per research, two branches by manufacturer origin. No models, costs, durations. |
| `rd-how-to-save-money-with-aircraft-multiple-purchase` | A discount for buying several aircraft at once: 0 % for one, +1 point per extra aircraft up to a cap of 5 %. Research raises the cap (up to +8 points in total), not the steps. |
| `rd-how-to-develop-the-cargo-option` | Cargo research unlocks freight aircraft and cargo services; bonus research grants characteristic points directly. |
| `903`, `841` (services) | Services are unlocked by research (two levels, one of two options per service) and switched on in a Services page; five options per service, centre is neutral. Costs and effects not given. |
| `what-is-the-lab-used-for` | The Lab converts unused R$ into dollars within a range of amounts; a better rate can be bought with a bonus currency. No base rate, frequency or limits. |
| `886` (banks) | Banks lend repeatedly. Each shows an interest rate that changes daily (min, max, last 7 days chart) and the most you can borrow now. An express loan: any amount up to the bank's maximum, choose a period (sets the weekly payment); a longer period raises the initial rate, a shorter one hurts the structural profit. Charges are added to the amount; total divided by the period is the weekly payment. Partial repayment lowers the weekly payment, full repayment closes the loan, the term can be shortened in one-week steps without lowering the rate. No penalties or credit rules. |
| `827` (financial markets) | Another loan type rated C to AAA by how well the player forecasts structural profit 8 days ahead; the rating sets the rate. |
| `cash-flow`, `how-does-the-cash-flow-forecast-work`, `crisis-management`, `how-does-my-accounting-work` | Loans are one line of the cash flow; repayments count against the structural profit as one seventh per week. |
| `knowledge-base/web-tutorial-all-about-express-loans`, `web-tutorial-services-and-rd` | video only, not used. |

Each rule below is marked **(source)** or **(ours)**. Where the source gives no number, it is ours.

## Rules for all new code (acceptance criteria, unchanged from round 5)

- **R1** coordination only in the database: existing aggregate `PESSIMISTIC_WRITE`; work claims
  `FOR UPDATE SKIP LOCKED`; first inserts under an advisory **xact** lock; no `synchronized`, Java
  locks, in-memory shared state, `@Version`, session advisory locks.
- **R2** no network call inside a transaction (this round adds no synchronous remote port).
- **R3** events and wallet commands only through the outbox (`DomainEventPublisher`), never
  `KafkaTemplate` in application or web code; listeners use the existing error handler (5 attempts,
  then DLT) and the inbox; every retry bounded.
- **R4** each mini transaction does one thing; multi-lock classes document their lock order; every
  new lock site gets a row in the ADR 0019 inventory and every new job a row in its jobs table.
- **Jobs** take a `JobLeases` lease, claim with `FOR UPDATE SKIP LOCKED` (batches <= 25), re-check in
  the domain, release in `finally`, register with `JobSchedules.jitteredInitialDelay`.
- **Frontend** zod at the HTTP boundary (`z.infer`, additive fields `.optional()`), React Query with
  `<feature>Keys`, polling only through `usePollUntilSettled`, rules in plain tested functions,
  tests on `shared/testing/render.tsx`.
- **Contract lesson (round 7):** every consumer record and zod schema accepts `null` and absent
  optional fields. Each agent writes a contract test with the producer's real JSON.
- New migrations use the numbers below, never edit an applied one. Each event goes into
  ARCHITECTURE.md section 7 (context table, topics, catalogue, consumers).

## Migrations, ports, topics (frozen)

| Item | Value | Owner |
|---|---|---|
| research-service | port 8090, schema `research`, gateway `/api/research/**`, `V1__create_research.sql` | Agent 1 |
| banking-service | port 8091, schema `banking`, gateway `/api/banking/**`, `V1__create_banking.sql` | Agent 2 |
| fleet | `V7__aircraft_model_unlock.sql` | Agent 2 |
| operations | `V2__study_discounts.sql` | Agent 2 |
| wallet, world, network, home-view, player | none | – |
| topics | `research.research.events.v1`, `banking.loan.events.v1`, key `playerId` | Agents 1, 2 |

Every new service's V1 contains its tables, `outbox_event` with the relay columns,
`processed_event` and `job_lease`. Port 8089 stays reserved for the progression service (round 9).

## A. Research service (Agent 1, ADR 0026)

Consumes (group `research-service`): `player.player.events.v1` (`PlayerCreated`: opens the player's
research profile), `world.world.events.v1` (`GameWorldStarted`: game clock, stored in the database),
`wallet.wallet.events.v1` (answers to its own requests only, matched by `requestId`).
Sends through its outbox: `wallet.DebitRequested` / `CreditRequested`.

### Money: research dollars are the wallet's `RESEARCH_POINTS` currency

- **(source)** research is paid in R$, and the Lab converts unused R$ to dollars.
- **(ours)** **Daily budget:** each game day the player is credited `budget = 200,000 + 100,000 ×
  labLevel` R$ (`labLevel` 0..4), `wallet.CreditRequested(RESEARCH_POINTS, budget, "research.budget")`,
  `requestId` = UUID v5 of `research:<playerId>:<gameDay>`, so a day never pays twice. Job
  `research.budget`: `research_cursor(player_id PK, last_credited_game_day)` claimed
  `FOR UPDATE SKIP LOCKED LIMIT 25`, one mini transaction per player per game day, at most **7** days
  caught up, the first cursor row inserted under advisory xact lock `research.cursor:<playerId>`
  when the profile is created (first day credited = the creation day).

### The research tree (reference data seeded in V1; names and numbers ours)

States per player and item: `LOCKED` (prerequisites missing), `AVAILABLE`, `PAYMENT_PENDING`,
`IN_PROGRESS`, `DONE`. A research is bought with R$ (`wallet.DebitRequested(RESEARCH_POINTS, cost,
"research.purchase")`, `requestId` = UUID v5 of `research:<playerId>:<researchId>`; a rejected debit
returns the item to `AVAILABLE`), then runs for its duration in **real time** (as aircraft delivery)
and completes in a job. **(ours)** At most **one** research is `PAYMENT_PENDING` or `IN_PROGRESS` per
player (partial unique index plus the player row lock). A late debit answer after the payment timeout
is refunded (`research.refund`) exactly like the other sagas.

**General track** (4 levels; level 1 open from the start). Per level the items below; "kind" is the
effect. **(ours)** Prerequisite of every item of level `n+1`: at least **3** non-bonus items of level
`n` are `DONE` **(source: several researches of open levels)**.

| Item id | Level 1 | Level 2 | Level 3 | Level 4 | Effect |
|---|---|---|---|---|---|
| `GEN-BANK-n` | 600,000 R$ / 5 min | 1,500,000 / 20 min | 4,000,000 / 60 min | 10,000,000 / 180 min | unlocks bank 2, 3, 4, 5 (see B) |
| `GEN-LAB-n` | 500,000 / 5 | 1,200,000 / 20 | 3,000,000 / 60 | 8,000,000 / 180 | `labLevel = n` (budget +100,000 R$/day, Lab limit, see below) |
| `GEN-TEAM-n` | 300,000 / 5 | 900,000 / 20 | 2,500,000 / 60 | 7,000,000 / 180 | audit fee discount total **10 / 20 / 30 / 40 %** |
| `GEN-OFFICE-n` | 300,000 / 5 | 900,000 / 20 | 2,500,000 / 60 | 7,000,000 / 180 | simulation fee discount total **15 / 30 / 45 / 60 %** |
| `GEN-CARGO-1` | 800,000 / 10 | – | – | – | cargo option flag (stored and published, no cargo yet) |
| `GEN-BONUS-n` | free / 1 min | free | free | free | needs **every** other item of level `n` done (source); grants `50 × n` characteristic points (stored and published, consumed by the progression round) |

`GEN-BANK-n` requires `GEN-BANK-(n-1)` done; likewise `LAB`, `TEAM`, `OFFICE` (levels of one kind
are a chain, source: "each level improves"). Staff perks and services research are **deferred**
(no staff or services context yet).

**Aircraft track.** **(source)** two branches by manufacturer. **(ours)** Branch WEST = makers
Kestrel and Aerolis, branch EAST = Meridian and Norrsky. KS-40, KS-70 and AL-100 are open from the
start. Every other model has one research `AIR-<modelId>`:

- cost `floor(price × 0.25)` R$; duration by runway category: 5 and 6 → 15 min, 7 → 30, 8 → 60,
  9 → 120, 10 → 180;
- prerequisites: the previous model **in price order within its branch** done, and a general level:
  category 8 needs any `GEN-*-2` done, category 9 any `GEN-*-3`, category 10 any `GEN-*-4`;
- chains: WEST `AL-140 → AL-330`; EAST `MR-170 → MR-200 → NS-230 → NS-260 → MR-300 → NS-400 → MR-500`;
- effect: `AIRCRAFT_UNLOCK modelId`.

**Deferred (recorded in ADR 0026):** the multiple-purchase discount (needs a quantity on aircraft
orders), services research, staff research, cargo aircraft, a bonus currency to improve the Lab rate.

### The Lab

- **(source)** converts spare R$ into dollars within an amount range; better rate with a bonus
  currency (**deferred**).
- **(ours)** Rate: `cashPerRp` per mille for game day `d` = `500 + (hash(d) mod 501)` (500..1000,
  `hash` a fixed documented function, same on every replica, no stored state); minimum `100,000` R$
  per conversion, maximum `1,000,000 × (1 + labLevel)`; **one** conversion per player per game day
  (`research.lab_limit`). Saga `LabConversion`: `wallet.DebitRequested(RESEARCH_POINTS, rp,
  "lab.convert")` then, on `WalletDebited`, `wallet.CreditRequested(CASH, floor(rp × rate / 1000),
  "lab.convert")` with request ids v5 of `lab:<conversionId>:debit|credit`; a rejected debit
  cancels it; same payment timeout job as research.

### Jobs

| Job (lease name) | Interval | Claim |
|---|---|---|
| `research.budget` | 30 s | cursors, as above |
| `research.completion` | 15 s | `IN_PROGRESS` with `completes_at <= now`, `SKIP LOCKED` <= 25, domain re-check, publishes `ResearchCompleted` |
| `research.payment-timeout` | 15 s | `PAYMENT_PENDING` research and lab conversions past `app.research.payment-timeout` (default 2 min), `SKIP LOCKED` <= 25 |

### Events (frozen)

`research.ResearchCompleted` v1 on `research.research.events.v1`, key `playerId`, payload
`{ playerId, researchId, track ("GENERAL"|"AIRCRAFT"), level, completedAt, effects: [ { kind, ref,
value } ] }` where `kind` is one of `BANK_UNLOCK` (ref = bankId), `AIRCRAFT_UNLOCK` (ref = modelId),
`AUDIT_DISCOUNT_PERCENT` (value = the player's new **total**), `SIMULATION_DISCOUNT_PERCENT` (total),
`LAB_LEVEL` (value = new level), `CARGO_UNLOCKED`, `CHARACTERISTIC_POINTS` (value = points granted).
Consumers ignore unknown kinds and use totals idempotently (max by `completedAt`).
`research.ResearchStarted` v1 `{ playerId, researchId, startedAt, completesAt }` (informational).

### HTTP API (frozen; player from the JWT only, foreign ids are 404)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/research` | `{ labLevel, dailyBudget, active: {researchId, status, completesAt}\|null, totals: {auditDiscountPercent, simulationDiscountPercent, cargoUnlocked}, items: [ {researchId, track, level, kind, name, cost, durationSeconds, prerequisites: [id], status, effects: [...] } ] }` |
| `GET` | `/api/research/{researchId}` | one item with `startedAt`, `completesAt` |
| `POST` | `/api/research/{researchId}/start` | `202 { researchId, requestId, status:"PAYMENT_PENDING" }`; errors `research.not_found` 404, `research.locked` 409, `research.already_done` 409, `research.busy` 409 |
| `GET` | `/api/research/lab` | `{ ratePerMille, minRp, maxRp, convertedToday }` |
| `POST` | `/api/research/lab/conversions` `{ rp }` | `202 { conversionId, status, rp, expectedCash }`; errors `research.lab_amount_out_of_range` 400, `research.lab_limit` 409 |
| `GET` | `/api/research/lab/conversions/{id}` | `{ conversionId, status, rp, cash }` |

## B. Banking service (Agent 2, ADR 0027)

Consumes (group `banking-service`): `research.research.events.v1` (`BANK_UNLOCK` effects →
`unlocked_bank` replica), `world.world.events.v1` (game clock), `wallet.wallet.events.v1` (own
answers by `requestId`). Sends `wallet.DebitRequested` / `CreditRequested` through its outbox.
All loan time is **game time** (a week = 10,080 game minutes, via the stored game clock).

### Banks (seeded; **ours**)

| bankId | Opens with | Max outstanding | Terms (weeks) | Annual rate band |
|---|---|---|---|---|
| `MINIBANK` | start (source: starter bank) | 2,000,000 | 4, 8, 12 | 8 % to 16 % |
| `HARBOUR` | `GEN-BANK-1` | 8,000,000 | 4, 8, 12, 26 | 6 % to 13 % |
| `NORTHLINE` | `GEN-BANK-2` | 25,000,000 | 8, 12, 26, 52 | 5 % to 11 % |
| `SUMMIT` | `GEN-BANK-3` | 80,000,000 | 8, 12, 26, 52 | 4.5 % to 9.5 % |
| `ATLAS` | `GEN-BANK-4` | 250,000,000 | 12, 26, 52, 104 | 4 % to 8 % |

- **(source)** rates change every day within a min and max, and the app shows 7 days of history.
  **(ours)** the daily rate is a pure function `rate(bank, gameDay) = min + (max − min) × smooth(h)`
  with `smooth` the mean of `hash(bank, d−1)`, `hash(bank, d)`, `hash(bank, d+1)` scaled to 0..1;
  stateless, identical on every replica, the 7-day history is the same function. Basis points.
- **(source)** a longer period raises the initial rate. **(ours)** `loanRate = dailyRate +
  20 bp × (termWeeks − 4)` per week beyond 4, never above `max + 400 bp`.
- **(source)** charges are added to the amount; total / period = weekly payment. **(ours)**
  `charges = floor(principal × loanRate × termWeeks / (10,000 × 52))`, `total = principal +
  charges`, `weeklyPayment = ceil(total / termWeeks)`.
- **(ours)** Limit: `outstanding(bank) + principal <= maxOutstanding`; minimum principal 10,000.
  No loan while the player has a `DEFAULTED` loan (`banking.defaulted`).

### Loan aggregate

`PENDING_DISBURSEMENT → ACTIVE → CLOSED` or `DEFAULTED`. Taking a loan: under the player's advisory
xact lock `banking.player:<playerId>` (limit check across banks), insert the loan and send
`wallet.CreditRequested(CASH, principal, "loan.disbursement")` (`requestId` v5 of `loan:<loanId>:disburse`);
on the wallet's credited answer → `ACTIVE`, first installment due one game week later, event
`LoanDisbursed`. A credit is never rejected; a missing answer is handled by the same timeout job.

- **Weekly installment** (job `banking.installments`, lease, `SKIP LOCKED` <= 25, interval 30 s):
  each due loan, one mini transaction: record installment `k` with `requestId` v5 of
  `loan:<loanId>:installment:<k>` and send `wallet.DebitRequested(CASH, weeklyPayment,
  "loan.installment")`. `WalletDebited` → `PAID` (remaining reduces by the payment), event
  `LoanInstallmentPaid`. `WalletDebitRejected` → `MISSED`: **(ours)** penalty 5 % of the payment is
  added to the remaining total, retry at the next game day, at most 3 misses in a row, the third
  makes the loan `DEFAULTED` (`LoanDefaulted`, blocks new loans until repaid). Last installment
  pays the exact remainder; remaining 0 → `CLOSED` (`LoanRepaid`).
- **(source)** partial repayment lowers the weekly payment; full repayment closes it; the term can
  be shortened in one-week steps without lowering the rate. **(ours)** `POST repayments {amount}`
  debits cash (`loan.repayment`, `requestId` from the client-less id v5 of `loan:<loanId>:repay:<n>`),
  then `remaining -= amount` and `weeklyPayment = ceil(remaining / weeksLeft)`; `repay-all` pays
  the exact remainder; `shorten {weeks}` reduces `weeksLeft` by that many weeks (min 1 left), same
  rate, `weeklyPayment` recomputed. Extending a term is not offered (the source describes
  shortening only).
- **(deferred)** financial-markets loans (rating from structural-profit forecasts needs the
  progression context), loan effect on the structural profit (events carry `weeklyPayment` so the
  progression round can subtract one seventh per day), market loans between players.

### Events (frozen, topic `banking.loan.events.v1`, key `playerId`)

`LoanDisbursed { loanId, playerId, bankId, principal, annualRateBp, charges, total, weeklyPayment, termWeeks }`,
`LoanInstallmentPaid { loanId, playerId, installment, amount, remaining }`,
`LoanInstallmentMissed { loanId, playerId, installment, amount, penalty, consecutiveMisses }`,
`LoanRepaid { loanId, playerId }`, `LoanDefaulted { loanId, playerId, remaining }`.

### HTTP API (frozen)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/banking/banks` | per bank: `bankId, name, unlocked, unlockResearchId, maxOutstanding, availableToBorrow, termsWeeks, rate: { currentBp, minBp, maxBp, last7DaysBp: [7 ints] }` |
| `GET` | `/api/banking/quote?bankId=&principal=&termWeeks=` | `{ annualRateBp, charges, total, weeklyPayment }`, no side effects |
| `POST` | `/api/banking/loans` `{ bankId, principal, termWeeks }` | `202 { loanId, status:"PENDING_DISBURSEMENT", principal, annualRateBp, charges, total, weeklyPayment }`; errors `banking.bank_locked` 409, `banking.amount_over_limit` 409, `banking.invalid_term` 400, `banking.invalid_amount` 400, `banking.defaulted` 409 |
| `GET` | `/api/banking/loans` / `/{loanId}` | loans (list newest first) / one with installments |
| `POST` | `/api/banking/loans/{loanId}/repayments` `{ amount }`, `/repay-all` | `202 { loanId, requestId }`; `banking.payment_pending` 409, `banking.loan_not_found` 404 |
| `POST` | `/api/banking/loans/{loanId}/shorten` `{ weeks }` | `200` loan |

## C. Upstream changes (Agent 2, in the banking branch, ADR 0028)

1. **Fleet** `V7__aircraft_model_unlock.sql`: `aircraft_model.unlock_research_id` (nullable; set to
   `AIR-<modelId>` for the nine gated models, NULL for KS-40, KS-70, AL-100), table
   `player_unlocked_model(player_id, model_id)` (PK both). New listener on
   `research.research.events.v1` (`AIRCRAFT_UNLOCK` effects, inbox, idempotent insert
   `ON CONFLICT DO NOTHING`). Ordering a gated model that is not unlocked: `409 fleet.model_locked`,
   checked **inside** the order transaction from the local replica (no remote call). The model list
   gains `locked` and `unlockResearchId` (additive). Aircraft already owned are never touched.
2. **Operations** `V2__study_discounts.sql`: `player_study_discount(player_id PK,
   audit_percent, simulation_percent, updated_at)`; listener for `AUDIT_DISCOUNT_PERCENT` and
   `SIMULATION_DISCOUNT_PERCENT` effects (keep the larger total, ignore older `completedAt`).
   Study fees: `fee = floor(baseFee × (100 − discount) / 100)`, base fees unchanged (audit
   `10,000 × trafficStars`, simulation 5,000). The stored `cost` is the discounted amount (refunds
   use it); the study response gains `baseCost` and `discountPercent` (additive).
3. **Wallet** (code only): extend the cash-flow category function with `loans` (`loan.disbursement`,
   `loan.installment`, `loan.repayment`) and `research` (`research.budget`, `research.purchase`,
   `research.refund`, `lab.convert`); unknown reasons stay `other`; tests updated.
4. **Gateway**: not touched by Agent 3 (Agents 1 and 2 own their own routes).
5. Contract tests: the consumer records accept `effects` with unknown kinds and missing optional
   fields.

## D. Frontend (Agent 3, ADR 0029)

- `/research`: the tree by track and level (states LOCKED / AVAILABLE / IN_PROGRESS / DONE with
  cost, duration, prerequisites by name and effects), start with a confirm dialog (it costs R$), the
  active research with a countdown polled by `usePollUntilSettled`, the daily budget and the R$
  balance (from the wallet response), the totals of discounts. State-to-colour/label rules and the
  prerequisite text in plain tested functions.
- Lab (section of `/research`): today's rate, min/max, converted-today flag, a conversion form with
  the expected cash, poll until `COMPLETED` or `CANCELLED`, invalidate wallet.
- `/bank`: banks with rate gauge (current between min and max) and the 7-day sparkline, locked
  banks naming the research needed (link to `/research`), a loan form (principal, term from the
  bank's terms, live quote from `GET quote`), the loan list with installments, partial repay,
  repay all, shorten (dialog with the new weekly payment preview computed by the same plain
  function as the backend), a defaulted warning; invalidate wallet and loans after each action.
- Fleet catalogue: locked models show a lock and the research needed, with a link; ordering is
  disabled with that reason; the server's `fleet.model_locked` is mapped to the same message.
- Operations studies: show `baseCost` struck through and the discounted `cost` with the percent when
  `discountPercent > 0`.
- Wallet cash flow is **not** part of this round's UI (a later round).
- Rules: zod for every response, `researchKeys` and `bankingKeys`, `usePollUntilSettled`, tests as
  in the acceptance criteria. Links from the Home action dock to `/research` and `/bank`.

## Ownership and files (disjoint, except trivial list conflicts)

| Agent | Branch | Owns |
|---|---|---|
| 1 | `feature/research-service` | `services/research-service/**`; its lines in `settings.gradle.kts`, `docker-compose.yml`, the three gateway ymls, CI (build, integration, image matrix), `scripts/local`, `.env.example`, README ports; ADR 0026; ARCHITECTURE sections 3 and 7 rows for research; ADR 0019 rows |
| 2 | `feature/banking-service` | the same list for `services/banking-service/**`; ADR 0027; ARCHITECTURE rows for banking; ADR 0019 rows; **and** the upstream changes of section C: fleet V7 and listener, operations V2 and listener and fee change, wallet category code, ADR 0028, ARCHITECTURE section 7 rows of the changed events and consumer tables |
| 3 | `feature/research-ui` | `frontend/web/**`; ADR 0029; ARCHITECTURE section 6 |

Agents 1 and 2 both edit the same lists in `settings.gradle.kts`, `docker-compose.yml`, the gateway
ymls, `ci.yml` and `scripts/local`; the integrator resolves those conflicts by keeping both sides.

## Tests CI must run

- Domain: the tree (prerequisite rules, bonus rule, one active research, level chains), daily
  budget formula, Lab rate function and range, loan quote (charges, weekly payment, rounding),
  rate function bounds and the 7-day history, repayment/shorten recalculation, missed installment
  penalty and default after three, limits per bank.
- Application with fakes: start research (rejected debit, late debit refund), completion publishes
  the right effects, budget catch-up cap, lab saga, loan disbursement saga, installment saga.
- Testcontainers: two `research.completion` / `research.budget` / `banking.installments` job
  instances never act twice on one row; sagas against a fake wallet; fleet unlock listener then
  order allowed; locked model order refused; operations discount applied to a study from a real
  `ResearchCompleted` payload; wallet categories.
- ArchUnit: round 5 rule classes in both new services.
- Frontend: schema tests (valid and invalid sample per response), the colour and prerequisite
  rules, poll stop conditions, quote preview, locked-model UI, discounted fee display.
- e2e (extended by the integrator): a research with a few seconds' duration (CI settings), the
  unlocked model can be ordered, a loan from MINIBANK raises the cash.

## Out of scope

Services and staff research, cargo aircraft and cargo revenue, multiple-purchase discount, Lab
bonus currency, financial-markets loans and ratings, loans in the structural profit (round 9),
stars and characteristics (round 9), the agenda, the shop.

## Renumbering of the progression brief (done by the integrator)

`docs/next/round-8-brief.md` becomes `docs/next/round-9-progression-brief.md`: round 9, ADR
numbers 0026 to 0028 become 0030 to 0032, the operations migration `V2__spending_level_and_round_trips.sql`
becomes `V3__...`, and the loan and research data (this round) are added to its consumers: bonus
research gives characteristic points, loan installments count one seventh per day against the
structural profit.
