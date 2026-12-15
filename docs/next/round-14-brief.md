# Brief: round 14: cargo in the structural profit; weekly taxes; belly cargo, cargo bonus research, cargo on Home

> Status: **brief, not implemented.** Frozen contract for round 14, written by the round 13 integrator
> on 2026-12-15. Three builders plus the integrator. The integrator checks the merged code against this
> file.
>
> Read first: `ARCHITECTURE.md` (sections 3, 5, 6, 7, 10, 12, 13), ADR 0018 and 0019 (outbox,
> coordination), 0017, 0031, 0036 and 0042 (operations: results, structural profit, payroll, forecast), 0044
> and 0045 (cargo and its upstream), 0026 (research), 0033 and 0034 (Pact, the frontend as consumer `web`), and
> `docs/next/round-13-brief.md` (its rules still hold). No new service: section 12 step 12 applies.

## Frozen numbers (read this table first)

| Item | Value |
|---|---|
| new service, port, topic, compose variable, gateway route, job | **none** (next free port stays 8094) |
| ADR cargo and taxes in the structural profit (operations) | **0047** (`0047-taxes-and-cargo-in-the-structural-profit.md`), operations agent |
| ADR cargo day event, belly cargo, cargo bonus research, cargo on Home | **0048** (`0048-cargo-day-event-belly-cargo-and-bonus.md`), cargo agent |
| ADR frontend | **0049** (`0049-frontend-taxes-and-cargo-extensions.md`), frontend agent |
| migrations | operations `V9__taxes_and_cargo_days.sql`; cargo `V2__belly_cargo_and_research_points.sql`; research `V4__tax_and_cargo_bonus.sql`; home-view `V10__home_cargo.sql`; **no other** (fleet, wallet, staff, banking, progression, network, world, player, auth) |
| new event | `cargo.CargoDayRecorded` v1 on the existing topic `cargo.services.events.v1` (key `playerId`) |
| changed events (additive, still v1) | `operations.DailyResultSettled` and `DailyResultUnpaid` gain `cargoProfit` (integer, may be negative) and `taxCharge` (integer >= 0); `fleet.AircraftAssigned` gains `bellyTonnes` (integer >= 0; absent = 0); `research.ResearchCompleted` gains kinds `TAX_INSTALMENTS` and `CARGO_POINTS` |
| new wallet reason | `tax.payment` (DEBIT, CASH), category **`taxes`** (new `CashFlowCategory.TAXES`) |
| new consumers | operations ← `cargo.CargoDayRecorded` (its existing `CargoEventsListener`); home-view ← `cargo.services.events.v1` (new listener and DLT) |
| branches and DONE files | `feature/taxes` → `DONE-taxes.md`; `feature/cargo-extensions` → `DONE-cargoextensions.md`; `feature/taxes-ui` → `DONE-taxesui.md` |
| READY files | `READY-taxes-pacts.md`, `READY-taxes-api.md` (operations agent); `READY-cargoextensions-pacts.md`, `READY-cargoextensions-api.md` (cargo agent) |
| next free numbers after this round | ADR **0050**, port **8094**, operations `V10`, cargo `V3`, research `V5`, home-view `V11`, fleet `V10`, staff `V4`, wallet `V5`, banking `V3`, progression `V2` |

---

## Sources (Help Center re-read on 2026-12-15)

Playrion's *Airlines Manager* Help Center (English), `https://help.airlines-manager.com/knowledge-base/<slug>/?lang=en`.
Everything here is in our own words. **No text, numbers, names or visuals are copied**; where a page shows example
brackets or a number of instalments, ours differ on purpose. Every rule is marked **(source)** or **(ours)**.

**Pages that failed this time:** none, so none needed a retry. Two tutorials loaded but hold only a video:
"opening a route according to my strategy" and "good choices when buying an aircraft" (the inventory listed both
as failed). There is **no** article of its own on taxes, on rent or on the airline value.

| Page | Loaded | What we take (our words) |
|---|---|---|
| `how-does-my-accounting-work` | yes | Tax is taken on Mondays, on a taxable income, in progressive brackets; a cargo bonus (a tax credit) is applied last; a research at the fourth general level lets the player pay in instalments; one seventh of the last tax counts in each day's structural profit. Its "rental fees" are weekly and it speaks of leases next to them; it does not say outright what they cover (we read them as **leased aircraft**). The formula of the taxable income is only in a picture: not used. |
| `how-does-the-cash-flow-forecast-work` | yes | Columns: turnover, flight costs, studies, loans, purchases and sales, miscellaneous (tax, transfers, payroll, cabin changes, rewards), total. No cargo column. |
| `cash-flow` | yes | The cash account lists recent incoming and outgoing movements. |
| `rd-how-to-develop-the-cargo-option` | yes | Cargo researches unlock freighters and services; its bonus researches give points straight to the cargo characteristics and open when everything else on their level is done. No numbers. |
| `947` (cargo strategies) | yes | Cargo can be mixed with passengers or be the whole strategy; a cargo airline earns a little less per aircraft and the tax credit makes up for it. No numbers in the text. |
| `841`, `stars-characteristics` | yes | Two cargo characteristics of 0 to 1,000; the stars follow the seven-day average of the structural profit. |
| `your-aircraft` | yes | Passengers and cargo share one payload on a passenger aircraft; a freighter takes no passengers. |
| `rd-what-is-the-general-research-used-for`, `rd-how-does-research-work` | yes | The instalment research sits on general level 4; a bonus research comes last on its level. |
| `general-ranking`, `my-airlines-profile` | yes | The airline value is shown next to the rank and on the profile; it does not change the rank. |
| `information-boards` (dashboard) | yes | Finances, ranking and results widgets; none is said to show cargo. |
| `agenda` | yes | Objectives with rewards (the inventory listed this page as failed). Not used this round. |
| `airlines-manager-faq` | yes | Nothing on taxes, value, cargo or rent; stars follow the seven-day average of the structural profit. |

---

## Rules for all new code (acceptance criteria)

- **R1** coordination only in the database: `PESSIMISTIC_WRITE` on aggregates you change, `FOR UPDATE
  SKIP LOCKED` for work claims, advisory **xact** locks for first inserts; never `synchronized`, Java
  locks, in-memory shared state, `@Version`, session advisory locks.
- **R2** no network call inside a transaction (this round adds no synchronous remote port).
- **R3** events and wallet commands only through the outbox (`DomainEventPublisher`); never `KafkaTemplate` in
  application or web code; listeners use the existing error handler (5 attempts, then DLT) and the inbox.
- **R4** each mini transaction does one thing; every new lock site gets a row in ADR 0019, with its lock order.
- **Job leases:** this round adds **no job**. The tax step runs inside `operations.settlement`, under its
  existing lease, `SKIP LOCKED` claims (<= 25) and release in `finally`. No bare `@Scheduled`.
- **One aggregate per transaction.** A settled day is never recomputed.
- **A replica that feeds a settlement applies from the next game day** (ARCHITECTURE.md section 13).
- **Frontend:** zod for every response (`z.infer`, additive fields `.optional()`), React Query with
  `<feature>Keys`, polling only through `usePollUntilSettled`, rules in plain tested functions, tests on
  `shared/testing/render.tsx`.
- **New contracts have pacts, including the frontend web pact**: every new or changed event and every
  frontend-to-backend endpoint ships in the same round with its consumer pact and its provider verification;
  the frontend pact tests call the **real** api functions; the provider states are the frozen strings below;
  **one provider state per response variant a screen distinguishes**; fixed examples only. `npm run test:pact`
  and `./gradlew pactConsumerTests` must leave `contracts/pacts` unchanged.
- New migrations use the frozen numbers; never edit an applied one. Migration tests follow the CI lessons in
  `docs/decisions/agent-cifix.md` and `agent-cifix2.md` (target the version under test, "starts empty" runs
  first, no `SET search_path` left on a pooled connection).
- Before freezing an e2e step, check it against `FitRule` (range and runway category): round 13's could not fly.

---

# Part 1. Cargo and taxes in the structural profit (operations agent, ADR 0047)

## T-a. Cargo counts one day later (ours; the source does not say whether cargo counts)

- `V9`: `cargo_day(player_id, game_day, net, recorded_at)` PK `(player_id, game_day)`, written from
  `cargo.CargoDayRecorded` by the existing `CargoEventsListener` (inbox; `ON CONFLICT DO NOTHING`: a cargo day is
  recorded once).
- The result of game day `D` carries **`cargoProfit(D)` = the net of the cargo day `D − 1`**, 0 when there is none.
  Operations and cargo settle the same midnight in no fixed order, so the same day would be a race; one day later
  the cargo day has had a whole game day to arrive. A cargo day that arrives even later is not counted (logged).
- An `UNPAID` cargo loss counts too, as an unpaid passenger day does.

## T-b. The structural profit

```
structuralProfit = profit − loanCharges − payroll + cargoProfit − taxCharge
```

- `daily_result` gains `cargo_profit BIGINT NOT NULL DEFAULT 0` and `tax_charge BIGINT NOT NULL DEFAULT 0 CHECK
  (tax_charge >= 0)`. `profit`, the wallet request and `carried_loss` are unchanged: cargo and taxes are paid by
  their own wallet requests and only **counted** here.
- Progression (stars, ranking), banking (the rating's judgement) and Home read `structuralProfit` as before: **no
  change in those services**, cargo and taxes count for them from the first day settled by the new version.

## T-c. The weekly tax (source: Mondays, progressive brackets, a cargo credit last, one seventh a day; base, brackets, rates and credit ours)

Aggregate **`TaxAccount`** (one per player): its assessments and its Monday payments. A tax week is Monday to
Sunday in game days. For a week `W` that starts on Monday `w`:

- `taxableIncome = max(0, Σ (profit − loanCharges − payroll + cargoProfit))` over the week's `daily_result` rows
  (taxes are not deductible). A week without a row gives no assessment.
- Brackets (ours), each rate only on its slice, every slice floored:

| from (CASH, exclusive) | to (inclusive) | rate |
|---|---|---|
| 0 | 50,000 | 0 |
| 50,000 | 250,000 | 500 bp |
| 250,000 | 1,000,000 | 1,000 bp |
| 1,000,000 | 5,000,000 | 1,500 bp |
| 5,000,000 | – | 2,000 bp |

- `cargoCredit = min(bracketTax, floor(max(0, Σ cargoProfit of the week) × 500 / 10,000))`; `tax = bracketTax −
  cargoCredit`.
- **Instalments:** `n` = 1, or the player's `TAX_INSTALMENTS` total (T-e) when the week is assessed. Instalment
  `k` (0-based) is due on Monday `w + 7 + 7k`; each is `floor(tax / n)`, the remainder goes to the first.
- **One payment per player and Monday `m`:** the sum of all instalments due on or before `m` and not billed yet;
  a sum of 0 makes no payment.
- **`taxCharge(D)` = `floorDiv(payment of D's Monday, 7)`**, as loan charges.

## T-d. When it runs (ours): a step of the settlement, so no day can miss its tax

- `SettlementCursor.nextStep` gets one more answer, **`AssessTax(monday)`**: the next day to settle is on or after a
  Monday that has not been billed (`tax_account.billed_through < monday of that day`). The step is its own mini
  transaction: cursor row `FOR UPDATE SKIP LOCKED` → `tax_account` row `PESSIMISTIC_WRITE` (first insert under
  the advisory xact lock `operations.tax:<playerId>`) → assess the last complete week, insert the payment, set
  `billed_through`, publish the debit. **Then** the day settles in the next mini transaction and reads its payment.
  The cursor is only locked, not changed.
- Days skipped by the catch-up limit: only the week before the Monday being billed is assessed; instalments that
  fell due meanwhile are in the same payment.
- The payment sends `wallet.DebitRequested` `tax.payment`, CASH, request id UUID v5 of `tax:<playerId>:<monday>`,
  status `PENDING` → `PAID` (`WalletDebited`) or `UNPAID` (`WalletDebitRejected`: no retry, no interest,
  **ours**; it still counts in `taxCharge`). Operations' existing `WalletEventsListener` gets a third request kind.
- `V9` tables: `tax_account(player_id PK, billed_through DATE NULL)`; `tax_assessment(player_id, week_start, taxable_income,
  bracket_tax, cargo_credit, tax, instalments, assessed_at)` PK `(player_id, week_start)`;
  `tax_payment(player_id, due_game_day, amount CHECK > 0, request_id UNIQUE, status, resolved_at)` PK `(player_id,
  due_game_day)`; `tax_instalments(player_id PK, instalments CHECK 1..12, completed_at)`.
- **Existing players:** no `tax_account` row and no back tax: the first step sets `billed_through` to the Monday of
  the next day to settle without assessing. The first tax is billed the Monday after.

## T-e. Instalments from research (source: a level-4 general research; our number)

- Operations' existing `ResearchEventsListener` stores `TAX_INSTALMENTS` (value = the new total, the larger
  wins) into `tax_instalments`. It changes only later assessments.

## T-f. Forecast (source: the forecast's columns; ours: which ones belong here)

- `GET /api/operations/forecast` days gain `cargoProfit` and `taxCharge`, and `structuralProfit` follows T-b.
  `ACTUAL`: from the result. `ESTIMATE` of day `D`: `cargoProfit` = the net of cargo day `D − 1`, else the newest
  known cargo day's, else 0; `taxCharge` = `floorDiv(payment of D's Monday, 7)` when billed, else one seventh of
  (the instalments already due that Monday + the first instalment of the tax on this week's results so far).
- Studies, purchases and sales, and the other miscellaneous movements are **not structural**: nothing is
  estimated for them (**ours**). The bank page shows last week's actual sums from the wallet summary (Part 3).

## T-g. HTTP API (player from the JWT)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/operations/taxes` | `{ gameDay \| null, nextTaxDay \| null, instalments, currentWeek: { from, to, taxableIncome, bracketTax, cargoCredit, tax } \| null, lastAssessment: { weekStart, taxableIncome, bracketTax, cargoCredit, tax, instalments } \| null, outstanding, brackets: [ { from, to \| null, rateBp } ], payments: [ { dueGameDay, amount, status: "PENDING" \| "PAID" \| "UNPAID" } ] (last 8, newest first) }`; `outstanding` = assessed instalments not billed yet; `currentWeek` = the results so far |
| `GET` | `/api/operations/results?days=` | each day gains `cargoProfit`, `taxCharge` |
| `GET` | `/api/operations/forecast` | each day gains `cargoProfit`, `taxCharge` |

---

# Part 2. The cargo day event, belly cargo, the bonus, Home (cargo agent, ADR 0048)

## C-a. `cargo.CargoDayRecorded` v1 (ours)

- Published in the transaction that writes the `cargo_day` row (its figures are final then, whatever the wallet
  answers): `playerId`, `gameDay`, `tonnes`, `revenue`, `flightCosts`, `serviceCost`, `net` (may be negative).
  Not published when `tonnes` and `net` are both 0: a reader treats a missing day as 0.

## C-b. Belly cargo (source: passengers and cargo share a payload; the rule and numbers ours)

- Fleet derives, without a migration: `bellyTonnes = floor(cabinUnits / 40) + floor((cabinUnits − usedUnits) / 10)`
  with `usedUnits = economy + 2 × business + 3 × first`; 0 for a freighter. Fewer installed seats leave more room. It
  depends on the cabin, not on the passengers of a day, so cargo needs nothing from operations.
- `fleet.AircraftAssigned` and the aircraft responses gain `bellyTonnes`; the model responses gain
  `bellyTonnesFullCabin`. A cabin change is refused while assigned, as today, so a segment's belly never changes.
- Cargo `V2`: `freighter_segment` gains `belly BOOLEAN NOT NULL DEFAULT FALSE`; an assignment with `cargoTonnes` 0 and
  `bellyTonnes` > 0 opens a belly segment (capacity = `bellyTonnes`). An aircraft assigned before this round
  carries none until its schedule is next changed (no backfill, **ours**).
- A belly departure costs `10 × bellyTonnes` per round trip (handling; operations already pays the flight).
  Capacity per direction = freighters + bellies; demand, rate and services apply to the sum.
- Belly cargo needs only `CARGO_UNLOCKED`.

## C-c. Research `V4` (source: both exist, at these places in the tree; effects' sizes and costs ours)

| researchId | track, level, kind | effects | cost R$ | duration s | requires |
|---|---|---|---|---|---|
| `CRG-BONUS-1` | `CARGO`, 1, `BONUS` | `CARGO_POINTS` `TRANSIT` 40 **and** `CARGO_POINTS` `COVERAGE` 40 (value = the new total) | 3,000,000 | 3,600 | all nine other `CARGO` items |
| `GEN-TAX-1` | `GENERAL`, 4, `TAX` (new kind, does not count for the level) | `TAX_INSTALMENTS` 4 | 6,000,000 | 7,200 | 3 items of level 3 (as the other level-4 items) |

- `V4` replaces `ck_research_item_kind` (adds `TAX`) and `ck_research_item_track_kinds` (`CARGO` also allows
  `BONUS`), and adds `TAX` only on `GENERAL`. `GEN-TAX-1` has `sort_order` 407, `CRG-BONUS-1` 810. The second
  effect uses `second_effect_ref` (V3) with the same value.
- Progression ignores both kinds (check its listener: `CARGO_POINTS` is not `CHARACTERISTIC_POINTS`).
- Cargo `V2`: `cargo_research_points(player_id, effective_from_game_day, transit, coverage, completed_at)` PK
  `(player_id, effective_from_game_day)`, from the next game day; `TRANSIT` and `COVERAGE` become `clamp(500 +
  services + research, 0, 1,000)`.

## C-d. API additions (additive)

- `GET /api/cargo`: `researchPoints: { TRANSIT, COVERAGE }`; each route gains `bellyAircraft` and
  `bellyCapacityPerDay`; `capacityPerDay` is the whole capacity, belly included.
- `GET /api/fleet/models`, `/models/{id}`: `bellyTonnesFullCabin`; `/aircraft`, `/aircraft/{id}`: `bellyTonnes`.

## C-e. Home (ours; the source shows no cargo widget)

- `V10`: `home_cargo(player_id PK, game_day, tonnes, revenue, net, event_at)`, the newest cargo day, from
  `cargo.CargoDayRecorded` (new `CargoEventsListener`, inbox, DLT; an older day is ignored under
  `PESSIMISTIC_WRITE`). `GET /api/home/me` gains `cargo: { gameDay, tonnes, revenue, net } | null`.

## C-f. Wallet

- `CashFlowCategory.TAXES("taxes")` for `tax.payment`, with its test. No migration.

---

## Pacts (descriptions and states frozen)

| Consumer ← provider | Interaction | Consumer test by / provider method by |
|---|---|---|
| operations ← cargo | `cargo.CargoDayRecorded v1`, `cargo.CargoDayRecorded v1: loss` | operations agent / cargo agent |
| operations ← research | `research.ResearchCompleted v1: tax instalments` | operations agent / cargo agent |
| wallet ← operations | `wallet.DebitRequested v1: tax.payment in CASH` | cargo agent / operations agent |
| home-view ← cargo | `cargo.CargoDayRecorded v1` (new file `home-view-service-cargo-service.json`) | cargo agent / cargo agent |
| cargo ← fleet | `fleet.AircraftAssigned v1: passenger aircraft with belly cargo` | cargo agent / cargo agent |
| cargo ← research | `research.ResearchCompleted v1: cargo points` | cargo agent / cargo agent |

Progression, banking and home-view do not read `cargoProfit` or `taxCharge`: their pacts with operations do not change.

Web provider states (`"player 11111111-2222-4333-8444-555555555555 is logged in and …"`), one per variant:

- Operations (operations agent): `"… and has paid a weekly tax"` (`lastAssessment` non-null, `currentWeek`, one
  `PAID` payment, `instalments` 1), `"… and pays taxes in instalments"` (`instalments` 4, `outstanding` > 0, one
  `PENDING`), `"… and has an unpaid tax"` (one `UNPAID`), `"… and has never been taxed"` (`lastAssessment` null,
  `payments` empty), `"… and has no tax week yet"` (`gameDay`, `nextTaxDay` and `currentWeek` null); results:
  `"… and has a day with cargo and taxes"`; forecast: `"… and has a forecast with cargo and taxes"`.
- Cargo (cargo agent): `"… and carries belly cargo on route DXB-LHR"`, `"… and has cargo research points"`.
- Fleet (cargo agent): `"… and has an aircraft with belly cargo"` (aircraft list and models).
- Research (cargo agent): `"… and sees the tax and cargo bonus researches"`.
- Home (cargo agent): `"… and has a cargo day on Home"`; the existing states answer `cargo` null.
- Wallet (cargo agent): `"… and has paid taxes"` (summary with a `taxes` category).

---

# Part 3. Frontend (frontend agent, ADR 0049)

- **`/bank`, new section "Taxes":** next tax day, this week so far (income, bracket tax, cargo credit, tax), the
  brackets with the player's slice marked, the last payments with their status in words, what is outstanding,
  a link to `GEN-TAX-1` while `instalments` is 1. Keys `taxKeys.overview`; no polling.
- **Forecast and results tables:** columns "Cargo" and "Taxes" (shown as 0 when the field is absent). Under the
  forecast, "Other movements, last 7 days" from the existing `GET /api/wallets/me/summary`: studies
  (`studies`), purchases and sales (`aircraft` + `network`), everything else that is not structural (`research`,
  `maintenance`, `refunds`, `other`). Actual sums, worded as such; a plain tested function groups them.
- **`/cargo`:** belly capacity per route, the research points beside the service points, the preview counts the
  whole capacity.
- **Fleet:** belly tonnes in the catalogue, the list, and live in the cabin form (a tested function mirroring
  C-b). **Research:** words for `TAX_INSTALMENTS` and `CARGO_POINTS`. **Cash flow:** label for `taxes`.
- **Home:** a cargo chip (yesterday's tonnes and net) with a link to `/cargo`, hidden while `cargo` is null.
- **Web pacts:** a new `taxesApi.pact.test.ts` and new interactions in the operations, cargo, fleet, research,
  home and wallet pact tests on the states above, all calling the real api functions.

---

## Ownership (disjoint, by service)

| Agent | Branch | Owns |
|---|---|---|
| **Operations agent** | `feature/taxes` | all of `services/operations-service/**`, including its consumer pact tests and its web provider states; `contracts/pacts/operations-service-*.json`; ADR 0047; ARCHITECTURE.md section 3 (operations row; glossary: Tax week, Tax account, Cargo credit) and section 7 (the two result events, operations' consumer rows); `docs/decisions/agent-taxes.md`, its READY and DONE files |
| **Cargo agent** | `feature/cargo-extensions` | all of `services/cargo-service/**`, `services/fleet-service/**`, `services/research-service/**`, `services/home-view-service/**`, `services/wallet-service/**`; `contracts/pacts/{cargo,home-view,wallet}-service-*.json`; ADR 0048; ARCHITECTURE.md section 3 (cargo, fleet, research, home-view, wallet rows; glossary: Belly cargo), section 6 (the Home block, backend side) and section 7 (`CargoDayRecorded`, `AircraftAssigned`, `ResearchCompleted`, home-view's and cargo's rows); `docs/decisions/agent-cargoextensions.md`, its READY and DONE files |
| **Frontend agent** | `feature/taxes-ui` | `frontend/web/**`, `contracts/pacts/web-*.json`, ADR 0049, ARCHITECTURE.md section 6 frontend tree; `docs/decisions/agent-taxesui.md`, `DONE-taxesui.md` |

**Shared files** (keep both sides on merge): ARCHITECTURE.md sections 3 and 7, ADR 0019 tables,
`docs/next/feature-inventory.md` (rows 12, 37, 41 only). Nobody edits `ci.yml`, `docker-compose.yml`, README or
`scripts/e2e-smoke.sh`: the integrator does.

**Order (the READY files).**
1. Each backend agent writes its **consumer** pact tests first, runs `pactConsumerTests` for its modules,
   commits the files and writes `READY-*-pacts.md` (descriptions and example payloads).
2. Each merges the other's branch once the other's `READY-*-pacts.md` exists, then writes its provider methods.
3. Each writes `READY-*-api.md` after its endpoints and web states. The frontend agent builds against the frozen
   tables from `main`, merges both branches when both `READY-*-api.md` exist, runs `npm run test:pact`, commits the
   `web-*.json` files, and finishes with a **complete** `npm test` run in its report.
4. The integrator merges `feature/cargo-extensions`, `feature/taxes`, then `feature/taxes-ui`, and runs nothing.

## Tests CI must run

- **Pact:** both regenerations leave `contracts/pacts` unchanged; every new interaction verified in `./gradlew build`.
- **Domain (operations):** bracket edges at 50,000 / 50,001 / 250,000 / 1,000,000 / 5,000,000; a negative week; the
  credit capped by the tax and 0 on a cargo loss; instalments with a remainder; overlapping instalments of
  several weeks in one payment; `AssessTax` before a Monday, after skipped days, once only; the first-ever step
  bills nothing; `cargoProfit` from `D − 1`, absent, negative; the T-b formula.
- **Domain (cargo side):** `bellyTonnes` with a full, half-empty and premium cabin, and 0 for a freighter; belly
  capacity and cost; the points clamp; no event for an empty day.
- **Application with fakes:** the tax step and the Monday's settlement as two transactions; payment paid and
  rejected; a replayed cargo day; Home ignoring an older cargo day.
- **Testcontainers:** operations `V9` on existing results (both new columns 0, no tax account) with two
  concurrent settlement runs billing each Monday once; cargo `V2`, research `V4` and home-view `V10` on existing
  rows; counts of `research_item` pinned to the version under test (69 at V3, 71 at V4).
- **ArchUnit:** the three rule classes stay green in every touched service.
- **e2e (integrator extends):** the round 13 cargo player: `cargoProfit` other than 0 on an operations day after
  its first cargo day, and `cargo` on Home; after one game Monday (up to seven game days, 3.5 min at CI speed)
  the first player, who flies at a profit, has a payment in `GET /api/operations/taxes`, a `tax.payment` debit in
  the `taxes` category and `taxCharge > 0` on a later day. **Every exact cash check of the first and third
  players must add the net of the `taxes` category**, as it does for `flights` and `staff`.

## Size and fallback

Round 14 is the size of round 12: no new service, one new aggregate. If the cargo agent runs long, **belly cargo
(C-b, its fleet fields, its pact, its web states and its screens) moves to round 15 as a whole**. If the operations
agent runs long, instalments (T-e, `GEN-TAX-1`) move; `n` is then always 1. Nothing else may be dropped.

## Round 15 and later (not in round 14)

- **Airline value (43)** (**source**: what selling every asset would bring; shown in the ranking, the profile and
  the accounts, without effect on the rank; no formula). Sketch (**ours**): cash + resale value of the aircraft +
  a share of the prices paid for hubs and routes − remaining loans, once per game day in progression. It needs a
  daily fleet value and a loan balance as events from three contexts, hence its own part.
- **Leased aircraft** with their weekly rent in the structural profit (**source**). We read "rental fees" in the
  accounts as leases, and we have none, so there is no rent before leasing exists.
- Staff jobs by freighter tonnes (`AircraftDelivered` with `cargoTonnes`); the agenda and objectives (28, now read);
  a tax rate or credit raised by research (**ours**); `SAFETY` bonuses (44).

## Out of scope

Any new service; leasing and rent; the airline value; alliance tax; back taxes, interest or penalties on unpaid
tax; estimates of purchases or studies; a Pact Broker.
