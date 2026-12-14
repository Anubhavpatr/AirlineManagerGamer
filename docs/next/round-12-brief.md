# Brief: round 12: staff training and managers; financial-markets loans with a rating; the structural forecast

> Status: **brief, not implemented.** Frozen contract for round 12, written by the round 11 integrator
> on 2026-12-15. Three builders plus the integrator. The integrator checks the merged code against this
> file.
>
> Read first: `ARCHITECTURE.md` (sections 3, 5, 6, 7, 10, 12, 13), ADR 0018 and 0019 (outbox,
> coordination), 0027 and 0036 (banking, extension), 0031 and 0038 (characteristics, services), 0033 and
> 0034 (Pact, the frontend as consumer `web`), 0035 and 0036 (staff, payroll), 0039 (orders), and
> `docs/next/round-11-brief.md` (its rules still hold).

## Frozen numbers (read this table first)

| Item | Value |
|---|---|
| ADR staff training and managers (staff levels, areas, gauges, the new event, the training term in operations) | **0041** (`0041-staff-training-and-managers.md`), training agent |
| ADR financial-markets loans, the credit rating and the structural forecast | **0042** (`0042-market-loans-rating-and-forecast.md`), finance agent |
| ADR frontend training, managers, market loans, rating and forecast | **0043** (`0043-frontend-training-market-loans-forecast.md`), frontend agent |
| migrations | staff `V2__training_and_managers.sql`; operations `V7__training_points.sql`; banking `V2__market_loans_and_rating.sql`; **no other** (wallet, fleet, research, network, world, player, progression, home-view, auth) |
| new service | **none** (no new port; **8093** stays the next free port) |
| new topics | **none** |
| new events | `staff.TrainingPointsChanged` v1 on the existing topic `staff.workforce.events.v1` (key `playerId`) |
| changed events | **none** (`staff.WorkforceChanged.dailyPayroll` keeps its meaning: the whole daily payroll, now with levels and managers) |
| new wallet reasons | `staff.training` (DEBIT, CASH, category `staff`); its refund is the existing `staff.refund` |
| new consumers of existing events | banking ← `operations.DailyResultSettled` and `operations.DailyResultUnpaid` (structural profit) |
| new jobs | **none** (the training timeout is a second claim of the existing `staff.hiring-timeout` job; forecasts are judged by the banking listener) |
| pact files | `contracts/pacts/<consumer>-<provider>.json`; frontend consumer `web` (ADR 0034) |
| branches and DONE files | `feature/training` → `DONE-training.md`; `feature/market-loans` → `DONE-marketloans.md`; `feature/training-ui` → `DONE-trainingui.md` |
| next free numbers after this round | ADR **0044**, port **8093**, operations `V8`, banking `V3`, staff `V3`, fleet `V9`, research `V3`, wallet `V5`, home-view `V10` |

---

## Sources (Help Center re-read on 2026-12-15)

Playrion's *Airlines Manager* Help Center (English), `https://help.airlines-manager.com/knowledge-base/<slug>/?lang=en`.
Everything here is in our own words. **No text, numbers, names or visuals are copied.** Where the source
gives a number we use a different number of our own; area names, level wages, costs and every formula are
ours. Every rule below is marked **(source)** or **(ours)**.

**Pages that failed this time:** none. All nine pages loaded (HTTP 200) on the first attempt. The
round 11 failures (connection resets on four pages, retried then) did not recur.

| Page | Loaded | What we take (our words) |
|---|---|---|
| `iata-how-to-train-my-staff` | yes | Untrained recruits give no bonus; staff climb levels (entry, professional, then manager); the player picks an area, a training and how many people to train; each area feeds three characteristics; training fills gauges and a full gauge turns into characteristic points; idle staff are paid without bonus. No cost, duration or gauge size given. |
| `iata-what-is-the-current-agency-workers-penalty` | yes | A salary grid by level (agency, recruit, entry, professional, manager), agency dearer than hired staff; bonuses counted per block of employees; entry staff touch one characteristic of their area, professionals two, managers three; a manager covers a fixed number of employees and makes each covered one cheaper; past that ratio managers cost more. The page gives a block size, a coverage ratio and a saving: **we use our own**. |
| `iata-how-to-manage-my-staff` | yes | Every hub, route and aircraft brings staff; agency or permanent; then training. Unchanged from round 10. |
| `827` (financial-markets loans) | yes | A second loan type with extra capacity; the player forecasts the structural profit eight days ahead; the forecast is judged against the actual figure; profit above the forecast is ignored, a shortfall lowers the rating (a small one less than a big one); a forecast far too low is not rewarded; one loan rarely moves the rating; the rating (C to AAA) is airline-wide, applies to every bank, and a better one means a lower rate. No thresholds, scores or rates given. |
| `how-does-the-cash-flow-forecast-work` | yes | A forecast by column for yesterday, today and tomorrow: turnover, flight costs, studies, loan repayments, purchases and sales, a miscellaneous column (taxes, transfers, payroll, rewards), and a total; indicative only. |
| `cash-flow` | yes | A cash account of the last couple of days of movements, with same-day flights grouped. (Our ADR 0025 history already covers this.) |
| `how-does-my-accounting-work` | yes | Unchanged: structural profit = the day's revenue minus payroll and maintenance minus a seventh of each weekly charge (rent, loans, alliance tax, last tax); its 7-day average sets stars and ranking; taxes by bracket, weekly. |
| `version-2-5-a-major-update-with` | yes | Staff sit in departments; training moves them from entry level to manager; higher levels earn more and give more. (Version history; nothing else used.) |
| `rd-what-is-the-general-research-used-for` | yes | General research has staff perks (easier hiring, better offices and similar), unnumbered. **Moved to round 13** (row 36). |

---

## Rules for all new code (acceptance criteria)

- **R1** coordination only in the database: `PESSIMISTIC_WRITE` on aggregates you change, `FOR UPDATE
  SKIP LOCKED` for work claims, advisory **xact** locks for first inserts; never `synchronized`, Java
  locks, in-memory shared state, `@Version`, session advisory locks.
- **R2** no network call inside a transaction (this round adds no synchronous remote port).
- **R3** events and wallet commands only through the outbox (`DomainEventPublisher`); never
  `KafkaTemplate` in application or web code; listeners use the existing error handler (5 attempts,
  then DLT) and the inbox; every retry bounded.
- **R4** each mini transaction does one thing; multi-lock classes document their lock order; every new
  lock site and claim gets a row in ADR 0019.
- **Job leases:** every job (and every new claim inside an existing job) takes a `JobLeases` lease, claims
  with `FOR UPDATE SKIP LOCKED` (<= 25), re-checks in the domain, releases in `finally`, registers with
  `JobSchedules.jitteredInitialDelay`; no bare `@Scheduled`.
- **Outbox-only publishing** for events and wallet commands. One aggregate per transaction (the
  ARCHITECTURE.md section 13 parent/child exception does not apply to anything in this round).
- **Frontend:** zod for every response (`z.infer`, additive fields `.optional()`), React Query with
  `<feature>Keys`, polling only through `usePollUntilSettled`, rules in plain tested functions, tests on
  `shared/testing/render.tsx`.
- **New contracts have pacts, including the frontend web pact**: every new or changed event,
  service-to-service call and frontend-to-backend endpoint ships in the same round with its consumer pact
  and its provider verification. The frontend pact tests call the **real** api functions (no local
  request helpers); the provider states are the frozen strings below. A consumer test states only what
  it reads; **one provider state per response variant a screen distinguishes** (each status value, each
  nullable block, each error code: ARCHITECTURE.md section 10); fixed examples only.
  `npm run test:pact` and `./gradlew pactConsumerTests` must leave `contracts/pacts` unchanged.
- New migrations use the frozen numbers; never edit an applied one. The new event goes into
  ARCHITECTURE.md section 7 (catalogue, topic table, consumers).

---

# Part 1. Staff training and managers (training agent, ADR 0041)

## T-a. Levels and wages

- Permanent workers now have a **level** (**source**: recruit, entry, professional, manager): `RECRUIT`
  (round 10's permanent worker, untrained, what hiring produces), `ENTRY` and `PROFESSIONAL` (each in one
  **area**), `MANAGER` (no area). Agency workers have no level. Every permanent worker, whatever the
  level, holds a job as in round 10 (`idle = max(0, permanent − jobs)`, `permanent` = all four levels).
- Wages per worker and game day (**ours**; the source gives a grid without usable numbers): agency 120,
  recruit 60 (unchanged), entry 70, professional 85, manager 160. Configured in `application.yml`
  (`app.staff.wages.*`) like round 10's.
- **Retirement** (`POST /api/staff/retirement { workers }`, unchanged API, idle workers only) takes
  recruits first, then entry workers, then professionals (each in area order `GROUND`, `CABIN`,
  `COMMERCIAL`, `TECHNICAL`), managers last (**ours**).

## T-b. Areas (ours) and the three characteristics each touches (source: three per area)

| area | label (ours) | A | B | C |
|---|---|---|---|---|
| `GROUND` | Ground operations | `RELIABILITY` | `SAFETY` | `VALUE_FOR_MONEY` |
| `CABIN` | Cabin service | `COMFORT` | `ONBOARD_EXPERIENCE` | `SAFETY` |
| `COMMERCIAL` | Sales and partners | `EXTRAS` | `VALUE_FOR_MONEY` | `COMFORT` |
| `TECHNICAL` | Engineering | `SAFETY` | `RELIABILITY` | `ONBOARD_EXPERIENCE` |

Four areas (**ours**; the source has more). A domain constant (`TrainingAreas`), not a table.

## T-c. Training (source: steps entry then professional, a headcount chosen; cost and timing ours)

- Steps and cost per worker (**ours**): `ENTRY` (recruit → entry in the chosen area) 400; `PROFESSIONAL`
  (entry → professional, same area) 900; `MANAGER` (professional of the chosen area → manager) 2,500.
- `POST /api/staff/training { area, step, workers }`: `workers` 1..1000; at most **one pending training
  per player** (partial unique index); a wallet saga exactly like hiring (ADR 0035): one
  `wallet.DebitRequested` `staff.training` for `workers × cost`, request id = the training's.
  `WalletDebited` → `TRAINED`, applied at once (**ours**: no duration) and capped at the workers still
  eligible then (excess refunded once with `staff.refund`); `WalletDebitRejected` → `REJECTED`; no answer
  within `app.staff.payment-timeout` → `TIMED_OUT` (a late debit refunded with `staff.refund`), as a
  **second claim of the existing `staff.hiring-timeout` job** (`FOR UPDATE SKIP LOCKED` <= 25, domain
  re-check, at most 40 batches; ADR 0019 row extended).
- Eligibility checked at the request (409 `staff.not_enough_trainable_workers`) and again when paid
  (capped). A pending hiring and a pending training may coexist (different rows), both under the
  workforce row's `PESSIMISTIC_WRITE`.

## T-d. Gauges and points (source: a gauge per area turns into points; sizes and values ours)

Per area, with `e` = its entry workers and `p` = its professionals (**ours**):

- gauge A fills with `e + p` units, gauge B with `p`, gauge C with `p` at half rate (`floor(p / 2)`);
  **gauge size 40 units**; each full gauge gives **10 points** to its characteristic:
  `points[A] += 10 × floor((e + p) / 40)`, `points[B] += 10 × floor(p / 40)`, `points[C] += 10 × floor(p / 80)`.
- (**source**: higher levels touch more characteristics: entry one, professional more.) Managers give no
  points (**ours**: they save money, T-e).
- `T[c]` = Σ over the four areas, capped at **150** per characteristic (**ours**). Derived from the
  current headcounts (retiring trained staff lowers it), never accumulated.
- Whenever any `T[c]` changes (training paid, retirement), staff publishes **`staff.TrainingPointsChanged`
  v1**: `playerId`, `points` (object with the six characteristics, integers >= 0, all six present),
  `changedAt` (ISO instant). Nothing is published when the points did not change.

## T-e. Managers (source: one per block of employees, a saving per covered employee, dearer past the ratio; numbers ours)

- One manager covers **40** non-manager permanent workers (**ours**). `covered = min(permanent − managers,
  managers × 40)`. Each covered worker costs **6 CASH less** per game day (**ours**; a flat amount).
- Past the ratio (`permanent − managers > managers × 40` and `managers >= 1`) every manager costs **40
  more** per game day (**ours**).
- `dailyPayroll = agency × 120 + recruits × 60 + entry × 70 + professionals × 85 + managers × (160 +
  overRatio ? 40 : 0) − covered × 6`, never below 0. `WorkforceChanged` carries it unchanged in shape.

## T-f. Operations (the training term; training agent)

- Operations `V7`: `training_points_history(player_id, effective_from_game_day, value_for_money, comfort,
  reliability, onboard_experience, extras, safety, changed_at)` PK `(player_id, effective_from_game_day)`;
  the listener of `staff.workforce.events.v1` (inbox, existing listener) writes the event's points with
  `effective_from_game_day` = the game day of `changedAt` + 1 (operations' `game_clock` replica); an older
  `changedAt` than the row of that day is ignored; insert-if-absent then `PESSIMISTIC_WRITE` (ADR 0019
  row). The settlement of day `D` reads the newest row with `effective_from_game_day <= D` (as services).
- `CharacteristicsRule`: every value becomes `formula + A[c] + S[c] + T[c]` (rounded half up, clamped
  0..1000); `SAFETY = 500 + S[SAFETY] + T[SAFETY]` (`A[SAFETY]` stays 0); no flight: `500 + A + S + T`.
- `GET /api/operations/characteristics` gains an additive `training` object (six integer keys, today's
  `T[c]`); the frontend reads it `.optional()`.

## T-g. HTTP API (staff, player from the JWT)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/staff` | round 10 body plus, additive: `levels: { recruits, entry: { GROUND, CABIN, COMMERCIAL, TECHNICAL }, professional: { GROUND, CABIN, COMMERCIAL, TECHNICAL }, managers }`; `training: { areas: [ { area, characteristics: [A, B, C], entry, professional, gauges: [ { characteristic, units, size, points } ] (three, in A B C order) } ] (four, in T-b order), points: { VALUE_FOR_MONEY, COMFORT, RELIABILITY, ONBOARD_EXPERIENCE, EXTRAS, SAFETY }, pending: <training body> \| null }`; `managers: { managers, coverPerManager, covered, savingPerDay, overRatio, surchargePerDay }`; `wages` gains `entryPerDay`, `professionalPerDay`, `managerPerDay`, `trainingCost: { ENTRY, PROFESSIONAL, MANAGER }` |
| `POST` | `/api/staff/training` `{ area, step, workers }` | `202 { requestId, area, step, workers, cost, status: "PAYMENT_PENDING", trained: null }`; errors `staff.invalid_area` 400, `staff.invalid_training_step` 400, `staff.invalid_workers` 400, `staff.not_enough_trainable_workers` 409, `staff.training_pending` 409 |
| `GET` | `/api/staff/training/{requestId}` | the same body; `status` `PAYMENT_PENDING \| TRAINED \| REJECTED \| TIMED_OUT`; `trained` the workers actually trained (null unless `TRAINED`); `staff.training_not_found` 404 |

## T-h. Pacts of this part (training agent)

| Consumer ← provider | Interactions (descriptions frozen) |
|---|---|
| operations ← staff | `staff.TrainingPointsChanged v1` (consumer test in operations' existing `StaffEventsPactTest`; provider method in staff's `StaffMessagePactProviderTest`) |
| wallet ← staff | `wallet.DebitRequested v1: staff.training in CASH` (consumer in wallet's existing `StaffCommandsPactTest`; provider method in staff's `StaffMessagePactProviderTest`); `staff.refund` unchanged |
| web ← staff | provider states in staff's `WebHttpPactProviderTest`: `"player <uuid> is logged in and has untrained staff"` (GET staff with recruits, POST training 202, the three 400 codes, `not_enough_trainable_workers` with a large `workers`, an unknown training id 404), `"… and has a training being paid"` (GET training `PAYMENT_PENDING`, `staff.training_pending` 409, `pending` non-null in GET staff), `"… and has trained staff and a manager"` (GET staff with gauges, points and the managers block; GET training `TRAINED`), `"… and has a rejected training"` (`REJECTED`), `"… and has a timed-out training"` (`TIMED_OUT`) |
| web ← operations | provider state in operations' `WebHttpPactProviderTest`: `"… and has training points"` (characteristics with the `training` block) |

---

# Part 2. Financial-markets loans, the rating, the structural forecast (finance agent, ADR 0042)

## M-a. The rating (source: C to AAA, airline-wide, moves over several loans; steps and scores ours)

- Seven ratings, worst to best (**source**: the ends C and AAA; the steps between are **ours**):
  `C`, `B`, `BB`, `BBB`, `A`, `AA`, `AAA`.
- A player's **score** 0..69 (**ours**), rating index = `floor(score / 10)` in that order. A new player
  starts at **25** (`BB`). One `credit_rating` row per player (banking `V2`), created on first use
  (insert-if-absent, then `PESSIMISTIC_WRITE`).
- **Judgement** of a forecast `f` against the actual structural profit `a` (both whole CASH, may be
  negative), with `base = max(|a|, 10,000)` for a forecast met and `max(|f|, 10,000)` for a shortfall
  (**ours**; **source**: profit above the forecast is ignored, a shortfall lowers the rating and a small
  one less, a forecast far too low is not rewarded):
  - `a >= f` (met): `gap = a − f`; `gap <= base × 10 %` → **+4**; `gap <= base × 25 %` → **+2**; else **0**.
  - `a < f` (shortfall): `gap = f − a`; `gap <= base × 5 %` → **−2**; `gap <= base × 20 %` → **−5**; else **−10**.
  - Integer arithmetic in basis points (`gap × 10,000 <= base × 1,000` and so on). Score clamped 0..69.
- Capacity for market principal outstanding, over all banks (**ours**): `C` 0, `B` 250,000, `BB` 500,000,
  `BBB` 1,000,000, `A` 1,500,000, `AA` 2,500,000, `AAA` 4,000,000. Separate from each bank's express
  maximum (**source**: its own capacity).
- Rate adjustment on a market loan (**ours**): `B` +200 bp, `BB` +100, `BBB` 0, `A` −50, `AA` −100,
  `AAA` −150, added to the bank's rate for the term (round 8 rule), floored at 100 bp. Express loans are
  unchanged.

## M-b. The market loan (source: forecast eight days ahead; the rest ours)

- `POST /api/banking/market-loans { bankId, principal, termWeeks, forecast }`: an unlocked bank, one of its
  terms, `principal` >= 10,000, `forecast` an integer (the player's structural profit for game day
  `today + 8`, **source**: eight days ahead). Refused: `banking.forecast_pending` 409 while the player has a
  market loan whose forecast is not judged yet (**ours**: one at a time); `banking.market_capacity_exceeded`
  409 (the ProblemDetail carries `capacity` and `outstanding`); `banking.no_results_yet` 409 when banking
  has no structural profit of the player in the last 7 game days (**ours**: nothing to forecast from).
- Otherwise a market loan is a `Loan` with `kind = MARKET` and the adjusted rate: same disbursement saga,
  installments, repayments, shorten and extend as express loans (ADR 0027, 0036), the same wallet
  reasons, the same `banking.loan.events.v1` events (no change: consumers see a loan).
- Banking `V2`: `loan.kind` (`EXPRESS` default for existing rows | `MARKET`), `market_forecast(loan_id PK,
  player_id, forecast_game_day, forecast, actual NULL, score_change NULL, judged_at NULL)`,
  `credit_rating(player_id PK, score, updated_at)`, `structural_profit_day(player_id, game_day,
  structural_profit, PK (player_id, game_day))`.
- **Judging:** banking consumes `operations.DailyResultSettled` and `operations.DailyResultUnpaid` v1
  (`playerId`, `gameDay`, `structuralProfit`; inbox) into `structural_profit_day` (insert-if-absent); then,
  in **the same listener, a separate mini transaction**, the player's unjudged forecast with
  `forecast_game_day <= gameDay` (`PESSIMISTIC_WRITE` on the `credit_rating` row, then the forecast row):
  `actual` = that day's structural profit when `forecast_game_day == gameDay`, else (the day had no
  result) the judgement counts as the worst shortfall (**−10**, `actual` null); the score changes once
  (the forecast row's `judged_at` is the backstop). A forecast is never judged twice.

## M-c. The structural forecast by column (operations; source: columns for yesterday, today, tomorrow; ours: only the structural columns)

- `GET /api/operations/forecast`: four days, `today − 1` (`ACTUAL` when that day's result exists, else
  `ESTIMATE`), `today`, `today + 1` and `today + 8` (the day a market loan taken today is judged on), all
  `ESTIMATE` (**ours**).
- Columns (**ours**; the source's purchases/sales, taxes and miscellaneous columns are round 13):
  `turnover`, `flightCosts`, `loanCharges`, `payroll`, `structuralProfit = turnover − flightCosts −
  loanCharges − payroll`.
- `ESTIMATE` (**ours**): `turnover` and `flightCosts` from the existing route-day rule
  (`RouteDayCalculator`) for the flights the player's assignment segments schedule on that day's weekday,
  with today's fares and the characteristics and services in force on that day as far as known today;
  `loanCharges` and `payroll` from today's `loan_charge` and `payroll_rate` replicas. `ACTUAL`: the daily
  result's `revenue`, `costs`, `loanCharges`, `payroll`, `structuralProfit`.
- New files only in operations (a `forecast` package in `domain`, `GetForecastQuery`, `ForecastController`,
  `ForecastResponse`); read-only, no lock, no migration.

## M-d. HTTP API (banking and operations, player from the JWT)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/banking/rating` | `{ rating, score, ratingFloor, nextRatingAt \| null, marketCapacity, marketOutstanding, pending: { loanId, forecastGameDay, forecast } \| null, judgements: [ { loanId, forecastGameDay, forecast, actual \| null, scoreChange, ratingAfter } ] }` (newest first, at most 10; `ratingFloor` = the score where the current rating starts, `nextRatingAt` null at `AAA`) |
| `GET` | `/api/banking/market-quote?bankId=&principal=&termWeeks=` | `{ bankId, principal, termWeeks, annualRateBp, ratingAdjustmentBp, charges, total, weeklyPayment, rating, forecastGameDay }`; errors as `POST /market-loans` except `forecast_pending` and `invalid_forecast` |
| `POST` | `/api/banking/market-loans` `{ bankId, principal, termWeeks, forecast }` | `202` with the loan body of `POST /api/banking/loans` plus `kind: "MARKET"` and `forecast: { forecastGameDay, forecast, actual: null, scoreChange: null }`; errors `banking.bank_not_found` 404, `banking.bank_locked` 409, `banking.invalid_term` 400, `banking.invalid_amount` 400, `banking.defaulted` 409, `banking.invalid_forecast` 400, `banking.forecast_pending` 409, `banking.market_capacity_exceeded` 409, `banking.no_results_yet` 409 |
| `GET` | `/api/banking/loans`, `/api/banking/loans/{loanId}` | additive `kind` (`EXPRESS \| MARKET`) and `forecast` (the block above, `null` for express loans) |
| `GET` | `/api/operations/forecast` | `{ gameDay \| null, days: [ { gameDay, kind: "ACTUAL" \| "ESTIMATE", turnover, flightCosts, loanCharges, payroll, structuralProfit } ] }`; `days` empty when `gameDay` is null |

## M-e. Pacts of this part (finance agent)

| Consumer ← provider | Interactions (descriptions frozen) |
|---|---|
| banking ← operations | `operations.DailyResultSettled v1: structural profit`, `operations.DailyResultUnpaid v1: structural profit` (consumer test `OperationsEventsPactTest` in banking; provider methods added to operations' `OperationsMessagePactProviderTest`) |
| web ← banking | provider states in banking's `WebHttpPactProviderTest`: `"player <uuid> is logged in and has a BB rating and no market loan"` (rating, quote, market loan 202, `invalid_forecast`, `invalid_term`), `"… and has a market loan waiting for its forecast day"` (rating `pending`, `forecast_pending`, loans with `kind` MARKET and an unjudged `forecast`), `"… and has a judged market loan"` (rating with a judgement, the loan's judged `forecast`), `"… and has a judged market loan without a result"` (`actual` null), `"… and has a C rating"` (`market_capacity_exceeded`), `"… and has no results yet"` (`no_results_yet`); the existing states for `bank_locked` and `defaulted` |
| web ← operations | provider states in operations' `WebHttpPactProviderTest`: `"… and has a forecast"` (yesterday `ACTUAL`), `"… and has a forecast without yesterday's result"` (yesterday `ESTIMATE`), `"… and has no game day yet"` (`gameDay` null, empty `days`) |
| web ← fleet (P12, round 11 debt) | three new provider states in fleet's `WebHttpPactProviderTest`: `"… and has a paid order"`, `"… and has a rejected order"`, `"… and has a timed-out order"`; the frontend moves the `PAID`, `REJECTED`, `TIMED_OUT` interactions onto them and drops the status regex |

---

# Part 3. Frontend (frontend agent, ADR 0043)

- **`/staff`** gains a **Training** section: the four areas, each with its three characteristics, the
  entry and professional counts and the three gauges (units of 40, points earned), a train form (area,
  step, workers 1..eligible, cost preview by a plain tested function) polled with `usePollUntilSettled`
  until `TRAINED`, `REJECTED` or `TIMED_OUT`; a pending training found on load is followed too. A
  **Managers** panel: managers, coverage (`covered` of `permanent − managers`), saving per day, the
  over-ratio surcharge as a warning. The levels next to the round 10 counts. Keys stay in `staffKeys`
  (`training` poll key added). A paid training invalidates staff, characteristics and Home.
- **Characteristics panel:** shows the `training` part when present (as services in round 11).
- **`/bank`** gains a **Market loans** section: the rating card (rating, score bar from `ratingFloor` to
  `nextRatingAt`, capacity and outstanding, the pending forecast, the last judgements with their score
  change), a market-loan form with the quote and a forecast field **prefilled with the `today + 8`
  estimate** of the forecast, and the forecast table (four days, five columns, `ACTUAL` marked). Keys
  `bankingKeys` (`rating`, `marketQuote`) and `forecastKeys` (operations). A market loan invalidates
  loans, rating, Home and the wallet. Rating words and judgement words are plain tested functions.
- **Fleet orders:** the `PAID`, `REJECTED` and `TIMED_OUT` interactions use the new fleet states (P12).
- **Web pacts (this agent):** new interactions in `staffApi.pact.test.ts`, `bankingApi.pact.test.ts`,
  `operationsApi.pact.test.ts` (forecast and the `training` block) and `fleetApi.pact.test.ts`, all calling
  the real api functions with the frozen states; `npm run test:pact` regenerates the `web-*.json` files,
  committed.

---

## Ownership (disjoint)

| Agent | Branch | Owns |
|---|---|---|
| **Training agent** | `feature/training` | `services/staff-service/**`; in `services/operations-service/`: `V7`, the training replica (persistence adapter, entity, repository, port), the staff listener's new case, `CharacteristicsRule`, `DayCharacteristics`, the `training` field of `CharacteristicsResponse`, `StaffEventsPactTest`, the `"has training points"` state; in `services/wallet-service/`: the `staff.training` → `staff` line of `CashFlowCategory` with its test and the wallet ← staff consumer interaction; ADR 0041; ARCHITECTURE.md section 3 (staff and operations rows, glossary: Level, Training area, Gauge, Manager) and section 7 (the new event, topic row, consumer row); ADR 0019 rows; `docs/decisions/agent-training.md`, `READY-training.md`, `DONE-training.md`. |
| **Finance agent** | `feature/market-loans` | `services/banking-service/**` (`V2`, rating, market loans, the operations listener, its pacts and `WebHttpPactProviderTest` states); in `services/operations-service/`: the new forecast files only, two provider methods in `OperationsMessagePactProviderTest`, the three forecast states; in `services/fleet-service/`: the three P12 states in `WebHttpPactProviderTest`; ADR 0042; ARCHITECTURE.md section 3 (banking row, glossary: Market loan, Credit rating, Forecast judgement, Structural forecast) and section 7 (banking consumer row); ADR 0019 rows; `docs/decisions/agent-marketloans.md`, `READY-finance-api.md`, `DONE-marketloans.md`. |
| **Frontend agent** | `feature/training-ui` | `frontend/web/**` (including the `*.pact.test.ts` files and the regenerated `contracts/pacts/web-*.json`), ADR 0043, ARCHITECTURE.md section 6 frontend tree; `docs/decisions/agent-trainingui.md`, `DONE-trainingui.md`. |

**Shared files** (both backend agents add to them; keep both sides on merge): operations
`config/UseCaseConfig.java` and operations `WebHttpPactProviderTest.java` (each agent adds its own `@State`
methods in its own block, marked with a comment naming the round and part).

**Order.**
1. The training agent commits operations `V7`, the replica, the `T[c]` term and the `training` field
   first, then the staff event and API, and writes `docs/decisions/READY-training.md` (API shapes,
   provider states). The finance agent merges `feature/training` once that file exists, **before** writing
   the forecast (it calls `DayCharacteristics`, whose signature changes).
2. The finance agent writes `READY-finance-api.md` after its endpoints and states. The frontend agent builds
   against the frozen tables from `main` and merges both backend branches when both READY files exist, to
   run `npm run test:pact` and commit the `web-*.json` files.
3. The integrator merges `feature/training`, then `feature/market-loans`, then `feature/training-ui`, and
   runs nothing. Expected conflicts: the two shared operations files, ADR 0019 tables, ARCHITECTURE.md
   sections 3 and 7, `contracts/pacts` (take the frontend agent's `web-*.json`, the backend agents'
   message pacts).

Each agent writes `docs/decisions/agent-<name>.md` and `DONE-<name>.md` with a "not verified locally"
list.

## Tests CI must run

- **Pact:** `./gradlew pactConsumerTests` and `npm run test:pact` leave `contracts/pacts` unchanged; the
  four new message interactions and every new web interaction verified in `./gradlew build`.
- **Domain:** wages per level and the payroll formula with and without managers, at the ratio edge and
  past it, floored at 0; retirement order; each training step's eligibility and cap; gauges at 39, 40,
  79, 80 units and the 150 cap; the event only on a change; `T[c]` in the characteristics with clamping
  and `SAFETY`; each judgement band at its edges (met and shortfall, negative actuals, the 10,000 floor of
  `base`), the score clamp, rating index, capacity and rate adjustment per rating, the 100 bp floor; the
  forecast columns for `ACTUAL` and `ESTIMATE`.
- **Application with fakes:** a training paid, capped with a refund, rejected, timed out, answered late;
  the points event published once per change; the replica in operations applied from the next game day;
  a market loan taken, refused while one is pending, over capacity, without results; a forecast judged
  once on its day, judged as missing when a later day arrives first, never twice (redelivery).
- **Testcontainers:** staff `V2` on existing rows (round 10 permanent workers become recruits); operations
  `V7`; banking `V2` (existing loans `EXPRESS`); two concurrent results judging one forecast once.
- **ArchUnit:** the three rule classes stay green in staff, operations, banking, wallet and fleet.
- **Frontend:** schema tests, the training form and its poll, gauges, the managers panel, the rating card,
  the market-loan form with the prefilled forecast, the forecast table, the order status interactions.
- **e2e (integrator extends):** first player (10 recruits from round 10): train 10 `ENTRY` in `GROUND` →
  `TRAINED`, `levels.entry.GROUND == 10`, gauge A at 10 units; train 2 `PROFESSIONAL` in `GROUND`, then 1
  `MANAGER` from `GROUND` → `managers.managers == 1`, `covered == 9`, `savingPerDay == 54`; train 11
  `ENTRY` → 409 `staff.not_enough_trainable_workers`; cash checks keep the staff category. Second player:
  `GET /api/banking/rating` → `BB`, score 25; `GET /api/operations/forecast` → four days; a market loan of
  100,000 over 4 weeks with the `today + 8` estimate → 202, a second one → 409 `banking.forecast_pending`;
  the judgement appears within about nine game days (raise the timeout to 360 s). No new compose variable.

## Round 13 and later (not in round 12)

- **Round 13:** **cargo** (37) as its own context, including cargo services; **staff research perks** (36:
  hiring, offices, managers' training, as general research effects into staff); the forecast's other
  columns (purchases and sales, taxes, miscellaneous) once taxes exist (41).
- **Later:** taxes and rent (with the forecast's tax column), the airline value (43), `SAFETY` bonuses
  (44), the Lab bonus currency (39, not planned).

## Out of scope

Cargo; staff research perks; taxes, rent and alliance tax; training durations and departments; the rating
on express loans; a market loan without a forecast; a Pact Broker; a new service.
