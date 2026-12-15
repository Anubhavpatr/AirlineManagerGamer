# Airline Manager: Architecture & Engineering Guide

> **Audience:** humans and AI coding agents (Claude Code). This is the source of truth for how
> code in this repository is structured. If code and this document disagree, fix the code or
> open an ADR (`docs/adr/`) that changes this document. Do not silently diverge.

---

## 1. What we are building

Every player who logs in lands on the same **Home screen**. The layout is identical for every
account; only the data differs:

| Home screen element | Example | Owning bounded context |
|---|---|---|
| Player avatar, rank stars, display name | Anubhav Patra, 3 stars | **Player** |
| Currency bar (four balances with "+" buttons) | 2,800 / 1 / $51,003,523 / 26,200,000 | **Wallet** |
| In-game clock | 05:26 AM Sun 09/12/2066 | **World** (game time) |
| Globe with route arcs and airports | Europe ↔ Middle East ↔ Africa | **Network** (routes, airports) |
| Fleet, hangar, HQ buildings buttons | | **Fleet**, **Infrastructure** (later) |
| Duty Free, lottery, tickets | | **Store**, **Rewards** (later) |
| Badges ("1", "!") on buttons | pending tasks / news | **Notifications** (later) |
| News, chat | | **Social** (later) |

The Home screen itself is **not** a domain. It is a **read model** (CQRS query side) that
composes facts published by the contexts above. See section 6.

---

## 2. Architectural style (non-negotiable rules)

1. **Domain-Driven Design.** Code is organised by bounded context first, by technical layer second.
2. **Hexagonal architecture (ports & adapters)** inside every service.
3. **One bounded context = one deployable service = one database schema.** No service reads
   another service's tables. Ever.
4. **Integration between contexts is asynchronous via Kafka domain events**, published with the
   **transactional outbox pattern**. Synchronous HTTP between services is allowed only for
   queries where staleness is unacceptable, and must go through a port + anti-corruption layer.
5. **Aggregates are the consistency boundary.** One transaction modifies one aggregate.
   Cross-aggregate consistency is eventual, driven by events.
6. **The domain layer has zero framework dependencies.** No Spring, JPA, Jackson, Kafka or
   Lombok imports in `..domain..`. This is enforced by ArchUnit tests (section 10).

---

## 3. Bounded contexts & context map

```
                         ┌───────────────────────┐
                         │   gateway-service     │  JWT validation, routing (no domain logic)
                         └──────────┬────────────┘
                                    │ HTTP
 ┌───────────────┬──────────────────┼──────────────────┬────────────────┐
 ▼               ▼                  ▼                  ▼                ▼
identity      player             wallet            network         home-view
(auth-svc)    (player-svc)       (wallet-svc)      (network-svc)   (home-view-svc)
  │ UserRegistered ▲  │ PlayerCreated ▲ │ WalletCredited    │ RouteOpened     ▲
  └────────────────┘  └───────────────┘ │ WalletDebited     │                 │
         │                    │         │                   │                 │
         └──────── all integration events on Kafka ─────────┴──────► projects ┘
```

| Context | Service | Type | Core aggregates | Publishes | Consumes |
|---|---|---|---|---|---|
| Identity & Access | `auth-service` | Generic | `UserAccount` | `UserRegistered` | – |
| Player | `player-service` | Supporting | `Player` | `PlayerCreated`, `PlayerProfileUpdated`; planned: `PlayerRankChanged` | `UserRegistered` |
| Wallet / Economy | `wallet-service` | Core | `Wallet`; read model: cash-flow history and summary over the `wallet_request` log ([ADR 0025](docs/adr/0025-wallet-cash-flow.md)) | `WalletOpened`, `WalletCredited`, `WalletDebited`, `WalletDebitRejected` | `PlayerCreated`; commands `DebitRequested`, `CreditRequested` on its own topic ([ADR 0006](docs/adr/0006-wallet-credit-debit.md)) |
| World | `world-service` | Supporting | `GameWorld` (clock), `Airport` and `Country` (read-only reference data: about 250 airports in 148 countries on six continents, with yearly passengers; traffic stars and tax per flight derived by configurable rules) ([ADR 0005](docs/adr/0005-world-context.md), [ADR 0014](docs/adr/0014-airport-markets-and-home-hubs.md)) | `GameWorldStarted` | – |
| Network | `network-service` | Core | `Route` ([ADR 0008](docs/adr/0008-network-context.md)), `Hub`, `RouteAudit` ([ADR 0015](docs/adr/0015-network-hubs-audits-and-pricing.md)) | `RouteOpeningRequested`, `RouteOpened`, `RouteOpeningCancelled`, `RouteClosed`, `HubOpened`, `HubPurchaseCancelled` (audits publish nothing); sends commands `DebitRequested` (route, hub, audit) and `CreditRequested` (refund of a late payment) to Wallet | `WalletDebited`, `WalletDebitRejected` (saga) |
| Fleet | `fleet-service` | Core | `Aircraft` (with its money requests); `AircraftModel` (read-only reference data; round 13: three freighters with `cargoTonnes` and no cabin, [ADR 0045](docs/adr/0045-cargo-upstream-and-staff-perks.md)) ([ADR 0011](docs/adr/0011-fleet-context.md)); `AircraftOrder` (1 to 10 aircraft of one model paid with one debit, then created one per fulfilment step) and the replica `purchase_discount_cap` (round 11, [ADR 0039](docs/adr/0039-multiple-aircraft-orders.md)) | `AircraftOrdered`, `AircraftDeliveryScheduled`, `AircraftDelivered`, `AircraftOrderCancelled`, `AircraftAssigned`, `AircraftUnassigned`, `MaintenanceCheckCompleted`, `AircraftSold` ([ADR 0020](docs/adr/0020-delivery-delay-and-selling-aircraft.md)); sends commands `DebitRequested` (purchase of one aircraft or of an order's total, checks) and `CreditRequested` (refund of a late payment, sale of an aircraft) to Wallet | `WalletDebited`, `WalletDebitRejected` (saga, for aircraft and orders); `RouteOpened`, `RouteClosed` (route replica); `GameWorldStarted` (game clock); `ResearchCompleted` (`AIRCRAFT_UNLOCK` effects into the `player_unlocked_model` replica; a gated model is ordered only once unlocked, [ADR 0028](docs/adr/0028-research-upstream-unlocks-and-discounts.md); `PURCHASE_DISCOUNT_CAP_BP` into `purchase_discount_cap`, the largest wins, round 11); runway categories from World over HTTP |
| Operations | `operations-service` | Core | `RouteMarket` (fares and their history), `DailyResult`, `MarketStudy`; `spending_level_history` (spending level, round 9); replicas `flown_aircraft` (assignment segments), `game_clock`, `loan_charge`, `characteristic_allocation` and `payroll_rate` (round 10); `service_setting_history` (twelve passenger services, settings −2..+2, round 11) and the replica `service_unlock`; the services catalogue is a domain constant; the replica `training_points_history` (staff training points per player from the next game day, round 12) and the replica `cargo_demand_penalty_history` (passenger demand lost to cargo services, from the next game day, round 13, [ADR 0045](docs/adr/0045-cargo-upstream-and-staff-perks.md)) ([ADR 0017](docs/adr/0017-operations-context.md), [ADR 0031](docs/adr/0031-operations-banking-home-progression-upstream.md), [ADR 0036](docs/adr/0036-payroll-and-loan-extension.md), [ADR 0038](docs/adr/0038-services.md), [ADR 0041](docs/adr/0041-staff-training-and-managers.md)); passenger characteristics (formula + research points + services points + training points) derived per game day | `FaresChanged`, `DailyResultSettled`, `DailyResultUnpaid` (round 9: additive `loanCharges`, `structuralProfit`; unpaid also `profit`, `revenue`, `costs`; round 10: additive `payroll`); sends commands `CreditRequested` (`flight.revenue`, `study.refund`) and `DebitRequested` (`flight.loss`, `route.study`) to Wallet | `RouteOpened`, `RouteClosed` (route markets); `AircraftAssigned`, `AircraftUnassigned` (flown-aircraft replica; freighters are ignored, round 13); `GameWorldStarted` (game clock); `WalletCredited`, `WalletDebited`, `WalletDebitRejected` (answers to its own requests); `ResearchCompleted` (audit and simulation discount totals into `player_study_discount`, [ADR 0028](docs/adr/0028-research-upstream-unlocks-and-discounts.md); `SERVICE_UNLOCK` effects into `service_unlock`, round 11, [ADR 0038](docs/adr/0038-services.md)); airports from World over HTTP (audits only); `LoanDisbursed`, `LoanTermsChanged`, `LoanRepaid`, `LoanDefaulted` (loan-charge replica); `CharacteristicPointsAllocated` (allocated research points); `WorkforceChanged` (payroll replica, round 10); `TrainingPointsChanged` (training points replica, round 12); `CargoServicesChanged` (demand penalty replica, round 13) |
| Banking | `banking-service` | Supporting | `Loan` (with its installments and repayments; `kind` `EXPRESS` or `MARKET`, a market loan with its forecast, round 12); `CreditRating` (score 0..69, the seven ratings, judges market-loan forecasts once, round 12, [ADR 0042](docs/adr/0042-market-loans-rating-and-forecast.md)); `Bank` (read-only reference data, five banks seeded); replicas `unlocked_bank`, `game_clock` and `structural_profit_day` (round 12) ([ADR 0027](docs/adr/0027-banking-context.md)) | `LoanDisbursed`, `LoanInstallmentPaid`, `LoanInstallmentMissed`, `LoanRepaid`, `LoanDefaulted`, `LoanTermsChanged` (round 9; reason `EXTEND` since round 10, [ADR 0036](docs/adr/0036-payroll-and-loan-extension.md)); sends commands `CreditRequested` (`loan.disbursement`, `loan.refund`) and `DebitRequested` (`loan.installment`, `loan.repayment`) to Wallet | `ResearchCompleted` (`BANK_UNLOCK` effects → unlocked banks); `GameWorldStarted` (game clock: installments run on game weeks); `WalletCredited`, `WalletDebited`, `WalletDebitRejected` (answers to its own requests); `DailyResultSettled`, `DailyResultUnpaid` (round 12: the structural profit that judges market-loan forecasts) |
| Research | `research-service` | Supporting | `PlayerResearch` (progress per item, its R$ payments), `LabConversion`; `ResearchItem` (read-only reference data, the tree seeded in V1; V2 adds the `SERVICES` track's 24 items and the fleet purchasing items `GEN-FLEET-1..3`, [ADR 0038](docs/adr/0038-services.md); V3 adds the `CARGO` track's nine items and the staff items `GEN-STAFF-1..3`, [ADR 0045](docs/adr/0045-cargo-upstream-and-staff-perks.md)); work rows `research_cursor` (daily budget) and `game_clock` ([ADR 0026](docs/adr/0026-research-context.md)) | `ResearchStarted`, `ResearchCompleted` (effects: `BANK_UNLOCK`, `AIRCRAFT_UNLOCK`, `AUDIT_DISCOUNT_PERCENT`, `SIMULATION_DISCOUNT_PERCENT`, `LAB_LEVEL`, `CARGO_UNLOCKED`, `CHARACTERISTIC_POINTS`; round 11: `SERVICE_UNLOCK`, `PURCHASE_DISCOUNT_CAP_BP`; round 13: `CARGO_SERVICE_UNLOCK`, `HIRING_DISCOUNT_PERCENT`, `TRAINING_DISCOUNT_PERCENT`, `MANAGER_COVER_BONUS`); sends commands `CreditRequested` (`research.budget`, `research.refund`, `lab.convert` in CASH) and `DebitRequested` (`research.purchase`, `lab.convert` in R$) to Wallet | `PlayerCreated` (profile and budget cursor); `GameWorldStarted` (game clock); `WalletCredited`, `WalletDebited`, `WalletDebitRejected` (answers to its own requests) |
| Progression | `progression-service` | Supporting | `Standing` (≤ 14 game days of structural profit, stars), `CharacteristicPoints` (pool and five allocated totals), `RankingSnapshot` (one per game day, with its entries); replicas `player_name` and `game_clock` ([ADR 0030](docs/adr/0030-progression-context.md)) | `StarsChanged`, `RankRecorded`, `CharacteristicPointsAllocated` | `DailyResultSettled`, `DailyResultUnpaid` (structural profit); `GameWorldStarted` (game clock: the ranking day); `PlayerCreated`, `PlayerProfileUpdated` (display names); `ResearchCompleted` (`CHARACTERISTIC_POINTS` effects) |
| Staff | `staff-service` | Supporting | `Workforce` (jobs per asset kind, permanent staff by level (recruits, entry and professional per training area, managers; round 12), its hiring and training requests), `PayrollCursor` (with its `payroll_day` rows); replicas `staffed_asset` (jobs per hub, route and aircraft, with tombstones), `research_perk` (the player's research perk totals, round 13, [ADR 0045](docs/adr/0045-cargo-upstream-and-staff-perks.md)) and `game_clock`; the training areas are a domain constant (`TrainingAreas`) ([ADR 0035](docs/adr/0035-staff-context.md), [ADR 0041](docs/adr/0041-staff-training-and-managers.md)) | `WorkforceChanged`, `TrainingPointsChanged` (round 12); sends commands `DebitRequested` (`staff.hiring`, `staff.payroll`, `staff.training`) and `CreditRequested` (`staff.refund`) to Wallet | `HubOpened`, `RouteOpened`, `RouteClosed` (jobs); `AircraftDelivered`, `AircraftSold` (jobs); `ResearchCompleted` (staff perks, round 13); `GameWorldStarted` (game clock: payroll days); `WalletCredited`, `WalletDebited`, `WalletDebitRejected` (answers to its own requests) |
| Cargo | `cargo-service` | Core | `CargoMarket` (one per route: rate and its history), `CargoServices` (one per player: six cargo services, settings −2..+2), `CargoDay` (one per player and game day: the cargo result and its wallet request); work row `cargo_cursor`; replicas `freighter_segment`, `cargo_unlock` and `game_clock`; the service catalogue is a domain constant ([ADR 0044](docs/adr/0044-cargo-context.md)) | `CargoServicesChanged`; sends commands `CreditRequested` (`cargo.revenue`) and `DebitRequested` (`cargo.loss`) | `RouteOpened`, `RouteClosed`, `AircraftAssigned`, `AircraftUnassigned`, `GameWorldStarted`, `ResearchCompleted`, `WalletCredited`, `WalletDebited`, `WalletDebitRejected` |
| Home view | `home-view-service` | Query/BFF | none (projection) | – | all of the above |

Relationships:

- **Identity → Player:** Customer/Supplier. Player listens to `UserRegistered` and creates a
  `Player` with `playerId = userId`. Identity knows nothing about players.
- **Player → Wallet:** Customer/Supplier. Wallet opens a wallet with starting balances on
  `PlayerCreated`.
- **Network ↔ Wallet:** opening a route, buying a hub (after the free first one) and an audit cost
  cash. Implemented as a **choreographed saga**: `RouteOpeningRequested` → wallet debits →
  `WalletDebited` / `WalletDebitRejected` → route becomes `ACTIVE` or `CANCELLED`; hubs and
  audits follow the same pattern ([ADR 0015](docs/adr/0015-network-hubs-audits-and-pricing.md)).
- **Operations → Progression:** Published Language. Progression records each day's structural
  profit from `operations.result.events.v1` and derives stars and the daily ranking; Operations knows
  nothing about stars ([ADR 0030](docs/adr/0030-progression-context.md)).
- **Operations → Banking (round 12):** Published Language. Banking records each day's structural profit from
  `operations.result.events.v1` and judges market-loan forecasts against it; Operations knows nothing about the
  rating ([ADR 0042](docs/adr/0042-market-loans-rating-and-forecast.md)).
- **Banking → Operations, Progression → Operations:** Operations replicates loan payments
  (`banking.loan.events.v1`) to charge one seventh of each weekly payment against the day's structural
  profit, and the allocated research points (`CharacteristicPointsAllocated`) into its passenger
  characteristics. Operations owns the characteristics and the structural profit; Progression owns the
  stars, the ranking and the points pool ([ADR 0031](docs/adr/0031-operations-banking-home-progression-upstream.md)).
- **Network, Fleet → Staff → Operations:** Staff derives jobs from the assets network and fleet publish,
  and Operations replicates the daily payroll from `staff.workforce.events.v1` to subtract it in the
  structural profit; Staff pays the payroll itself through the wallet
  ([ADR 0035](docs/adr/0035-staff-context.md), [ADR 0036](docs/adr/0036-payroll-and-loan-extension.md)). Since
  round 12 Operations also replicates the staff training points from the same topic and adds them to the
  characteristics from the next game day ([ADR 0041](docs/adr/0041-staff-training-and-managers.md)).
- **Network, Fleet, Research → Cargo → Operations (round 13):** Published Language. Cargo follows network's routes,
  fleet's freighters and the cargo research, and settles its own daily result with the wallet. Operations replicates the
  passenger demand penalty of the specialised cargo services from `cargo.services.events.v1`; it knows nothing about
  tonnes or rates ([ADR 0044](docs/adr/0044-cargo-context.md)).
- **Everyone → Home view:** Published Language (versioned JSON events). Home view is a
  conformist downstream consumer.
- **Contracts (round 9):** every event relationship above, and World's airport HTTP API used by
  network, fleet and operations, is a consumer-driven Pact contract in `contracts/pacts`
  (`<consumer>-<provider>.json`, written by the consumer's tests, verified by the provider's build;
  [ADR 0033](docs/adr/0033-pact-contract-testing.md), section 10).
- **Browser → every service (round 10):** the frontend is Pact consumer `web`: every endpoint it
  calls through the gateway is a `web-<service>.json` contract written by `npm run test:pact` from
  the real api functions and zod schemas, verified by each service's `WebHttpPactProviderTest`
  ([ADR 0034](docs/adr/0034-frontend-pacts-and-broker.md)). No Pact Broker: one repository, one
  commit per release.

### Ubiquitous language (use these exact words in code)

| Term | Meaning |
|---|---|
| **User account** | Login identity (username, email, password hash). Identity context only. |
| **Player** | The in-game persona of a user account. Same id as the user account. |
| **Airline** | The company a player runs. Owned by Player context (name, logo, hub). Planned: needs airports (World) first ([ADR 0002](docs/adr/0002-player-context.md)). |
| **Rank** | Player level, displayed as stars. |
| **Wallet** | All balances of one player. |
| **Currency** | `CASH` ($), `CREDITS` (C coin, premium), `PRESTIGE` (pink jersey icon), `RESEARCH_POINTS` (flask). Rename in one place, `Currency` enum, if the game design uses other names. |
| **Game time** | In-world time. Runs faster than wall-clock time; derived, never stored per player. |
| **Route** | A scheduled connection between two airports operated by an airline. |
| **Hub** | An airport where an airline is based. Network context: bought per airport (the first one free); every route starts at one of the player's active hubs ([ADR 0015](docs/adr/0015-network-hubs-audits-and-pricing.md)). |
| **Gross price** | A route's undiscounted opening price: 50,000 + 100 per great-circle km. |
| **Discount** | The share of the gross price a hub subsidises for its next route: 70 %, then × 0.85 per route ever opened there (closing does not give it back), never below 0. |
| **Audit** | A paid study of a route before opening it: distance, route category, traffic stars, tax, weekly demand per class and the price quote, snapshotted when the fee is paid. |
| **Traffic stars** | 1–5, World's rating of an airport's passenger traffic; an audit costs 10,000 per star of the destination. |
| **Aircraft** | One plane a player owns, bought from the catalogue. Has a registration (`AM-XXXX`), a cabin, wear and an age band. Fleet context. |
| **Aircraft model** | A catalogue entry (range, cruise speed, runway category, cabin units, price, check costs). Fictional makers and models. |
| **Cabin** | Seats per class: Economy (1 cabin unit), Business (2), First (3). |
| **Assignment** | An aircraft flying one of the player's active routes a number of round trips (rotations) a week. |
| **Wear** | 0–100 %, grows with game hours flown (faster in older age bands); at 80 % the aircraft may not fly. Check A or D sets it back to 0 (D also resets the age band). |
| **Runway category** | 1–10, derived by World from an airport's runway length; a model needs at least its own category at both ends of a route. |
| **Traffic stars** | 1–5, derived by World from an airport's yearly passengers (defaults: below 5 M = 1, 15 M = 2, 30 M = 3, 60 M = 4, otherwise 5; [ADR 0014](docs/adr/0014-airport-markets-and-home-hubs.md)). |
| **Market size** | 1–10, World's size of an airport's passenger market (ADR 0023); 5 when unknown. Operations multiplies the two ends' sizes for a route's demand. |
| **Route market** | Operations' view of one route: its terms (distance, market sizes), the fares and their history ([ADR 0017](docs/adr/0017-operations-context.md)). |
| **Fare** | The price of one seat on one leg, per class (economy, business, first), whole CASH. Allowed from half to twice the reference fare; changeable once per game day, effective the next game day. |
| **Reference fare** | Operations' "ideal" fare per class: `40 + 0.09 × km` for economy, × 2.6 business, × 4.5 first. Revenue peaks there if all demand is carried. |
| **Demand** | Passengers who want to fly a route, per class and direction: weekly at the reference fare, falling linearly to zero at twice it; per day = weekly / 7. Derived, never stored. |
| **Offered seats** | Seats of a class flown on a route in a game day: Σ seats × that day's departures over its aircraft. |
| **Load factor** | Carried passengers / offered seats of a class, the same for every aircraft on the route. |
| **Game day** | A UTC calendar day of game time. A departure at minute `m` of the week flies on weekday `m / 1440` (Monday 0). |
| **Daily result** | One player's revenue, costs and profit for one complete game day, settled with the wallet once (`SETTLED`, or `UNPAID` when the wallet refused the loss). |
| **Carried loss** | A refused loss, taken into the next settled day's net amount. |
| **Settlement** | Computing a player's daily result after the game day ends and asking the wallet for the net amount (credit or debit). |
| **Market study** | A paid Operations study: a **simulation** (a route at trial fares, not applied) or a **market audit** (an airport pair's ideal fares and demand). Not the Network context's older route audit. |
| **Bank** | A lender of the Banking context: a maximum outstanding amount, the loan terms it offers (weeks) and a daily rate band. Minibank is open from the start; the others open with a General research ([ADR 0027](docs/adr/0027-banking-context.md)). |
| **Loan** | Money a player borrowed from a bank: principal, annual rate (basis points), charges, total = principal + charges, a term in game weeks, a weekly installment and what remains. `PENDING_DISBURSEMENT` → `ACTIVE` → `CLOSED`, or `DEFAULTED`. |
| **Daily rate** | A bank's annual rate on one game day, between its minimum and maximum: deterministic from the bank and the day; the loan rate adds a term surcharge (20 bp per week beyond 4, capped at the maximum + 400 bp). |
| **Installment** | One weekly debit of a loan, a game week after the disbursement and then every game week; the last one pays the exact remainder. A refused one is **missed**: 5 % penalty, retried the next game day; three in a row **default** the loan. |
| **Repayment** | A player's early payment of part or all of a loan's remainder; the weekly installment is recalculated over the weeks left. |
| **Extension** | Lengthening a loan's remaining term by whole weeks, up to the bank's longest term; the rate keeps running on the extra weeks, so their charges are added to the loan (round 10, [ADR 0036](docs/adr/0036-payroll-and-loan-extension.md)). Its opposite, **shortening**, adds nothing. |
| **Structural profit** | A game day's `revenue − costs − loanCharges − payroll` (Operations; round 9 without payroll, round 10 with it). Accounting only: the wallet still settles `profit`, and staff pays the payroll itself. |
| **Market loan** | A financial-markets loan (round 12, [ADR 0042](docs/adr/0042-market-loans-rating-and-forecast.md)): a `Loan` of `kind` `MARKET`, taken with a **forecast** of the structural profit of game day `today + 8`, at the bank's rate for the term moved by the credit rating (floored at 100 bp); its own capacity over all banks, outside each bank's express maximum; one unjudged forecast at a time. Otherwise exactly an express loan. |
| **Credit rating** | A player's airline-wide rating `C`, `B`, `BB`, `BBB`, `A`, `AA`, `AAA` = `floor(score / 10)` of a score 0..69 (start 25, `BB`); sets the market capacity and the rate adjustment. Moves only by forecast judgements. |
| **Forecast judgement** | The one-time score change of a market loan's forecast `f` against the day's actual structural profit `a`: met (`a >= f`) +4 / +2 / 0 within 10 % / 25 % / beyond, shortfall −2 / −5 / −10 within 5 % / 20 % / beyond (base `max(|a|, 10,000)` met, `max(|f|, 10,000)` short); no result for the day −10. |
| **Structural forecast** | Operations' indicative forecast by column (round 12): `turnover`, `flightCosts`, `loanCharges`, `payroll`, `structuralProfit` for `today − 1` (`ACTUAL` once settled), `today`, `today + 1` and `today + 8` (the day a market loan taken today is judged on), estimated with the settlement's own rules. |
| **Loan charges** | `floorDiv(Σ weeklyPayment of the player's active and defaulted loans, 7)`, stored on the day's daily result when it is settled. |
| **Seven-day average** | `floorDiv(Σ structural profit of the 7 game days ending at a day, 7)`; a missing day counts 0. Derived, never stored. |
| **Workforce** | A player's staff (Staff context, round 10): the **jobs** their hubs, routes and aircraft bring, and the **permanent workers** hired for good. Agency and idle workers are derived from both. |
| **Agency worker** | Fills a job no permanent worker holds: `max(0, jobs − permanent)`; paid more per day; leaves by itself when the job goes. |
| **Permanent worker** | An agency worker hired for good for a one-off hiring cost; paid less per day. **Idle** when there are more permanent workers than jobs (`max(0, permanent − jobs)`): still paid; can be retired. |
| **Payroll** | A workforce's daily wages, `agency × agency wage + permanent × permanent wage` (round 12: each level its own wage, managers' saving and surcharge, floored at 0), debited by staff once per game day and subtracted in the structural profit; a refused day is carried into the next. |
| **Level** | A permanent worker's grade (Staff, round 12, [ADR 0041](docs/adr/0041-staff-training-and-managers.md)): `RECRUIT` (what hiring produces, untrained), `ENTRY` and `PROFESSIONAL` (each in one training area), `MANAGER` (no area). Each level has its own daily wage; every level holds a job. Agency workers have no level. |
| **Training area** | `GROUND`, `CABIN`, `COMMERCIAL`, `TECHNICAL` (Staff, round 12): a domain constant (`TrainingAreas`); each feeds three characteristics A, B, C. **Training** moves workers one level up in an area (`ENTRY` from recruits, `PROFESSIONAL` from the area's entry workers, `MANAGER` from its professionals) for a one-off cost per worker, paid like a hiring, applied at once. |
| **Gauge** | One of an area's three counters (Staff, round 12): A fills with entry + professionals, B with professionals, C with half the professionals; every 40 units give 10 **training points** to its characteristic; the points `T[c]` are summed over the areas, capped at 150, derived from the headcounts (never accumulated), and added to the characteristics by Operations from the next game day. |
| **Manager** | A permanent worker of the top level (Staff, round 12): covers 40 non-manager permanent workers, each covered one 6 CASH a day cheaper; past that ratio every manager costs 40 more a day. Gives no training points. |
| **Stars** | 0–10, the highest level whose threshold (5,000 … 3,000,000 CASH a day) is at most the current seven-day average; lost when it falls. Not World's traffic stars. |
| **Tier** | `NONE` (0 stars), `REGIONAL` (1–3), `CONTINENTAL` (4–6), `GLOBAL` (7–10): the ranking filter. |
| **Ranking** | One snapshot per game day: every player with a recorded day in the 14 days before, by seven-day average; dense positions. |
| **Characteristic points** | Points from research (`CHARACTERISTIC_POINTS` effects) a player allocates, in steps of 10 and at most 300, to a passenger characteristic. Final. |
| **Passenger characteristics** | `VALUE_FOR_MONEY`, `COMFORT`, `RELIABILITY`, `ONBOARD_EXPERIENCE`, `EXTRAS`, `SAFETY`: 0–1000 per game day, derived by Operations; they move demand and extra revenue. |
| **Spending level** | −500..+500, a player's per-flight cost scale (× `(10,000 + level) / 10,000`), from the next game day, once per game day. |
| **Service** | One of twelve passenger services in three groups (`GROUND`, `CABIN`, `PARTNERS`), a domain constant of Operations (round 11, [ADR 0038](docs/adr/0038-services.md)). Each has a main characteristic, a counterweight (`VALUE_FOR_MONEY`) and a cost per passenger per step. |
| **Service setting** | −2..+2 per service and player, 0 neutral, negative the budget side and positive the premium side; from the next game day, once per game day; ±2 locked until the matching `SERVICES` research is done. The day's settings add signed points to the characteristics and a cost per passenger to each route line (floored at 0). |
| **Aircraft order** | Fleet's purchase of 1 to 10 aircraft of one model and cabin: one wallet debit for the total, then one aircraft created per mini transaction (id v5 `order:<orderId>:<n>`). `PAYMENT_PENDING` → `PAID` → `COMPLETED`, or `REJECTED`, or `TIMED_OUT` (a late debit is refunded). Not the single-aircraft purchase, which stays (round 11, [ADR 0039](docs/adr/0039-multiple-aircraft-orders.md)). |
| **Purchase discount** | `min(cap, 150 bp × (quantity − 1))` off each aircraft of an order; the **cap** is 600 bp, raised by the fleet purchasing research to 800 / 1,000 / 1,200 bp. Unit price `price − floor(price × bp / 10,000)`. |
| **Cargo market** | Selling tonnes on one of the player's routes (Cargo context, round 13, [ADR 0044](docs/adr/0044-cargo-context.md)): the route's demand in tonnes per game day and direction, its cargo rate and the rate's history. Not operations' route market, which sells seats. |
| **Cargo rate** | Whole CASH per tonne on one leg. The **reference rate** is `60 + floor(km / 10)`; allowed from half to twice it, changeable once per game day, effective the next game day. |
| **Cargo service** | One of six services in two groups (`HANDLING`, `COMMERCIAL`), a domain constant of Cargo. Settings −2..+2 as the passenger services, ±2 locked until its `CARGO` research is done. `BONDED_WAREHOUSE` and `NIGHT_FREIGHTER_SLOTS` are **specialised**: each positive step costs 100 bp of passenger demand. |
| **Freighter** | An aircraft whose model has `cargoTonnes` above 0 and no cabin (`cabinUnits` 0, every seat 0): it carries tonnes and no passengers. Ordered, scheduled, checked and sold by Fleet like any aircraft, unlocked by a `CARGO` research; Cargo sees its assignments as segments in game time; Operations ignores it (round 13, [ADR 0044](docs/adr/0044-cargo-context.md), [ADR 0045](docs/adr/0045-cargo-upstream-and-staff-perks.md)). |
| **Cargo day** | A player's cargo result of one complete game day: tonnes, revenue, flight costs, service cost, net. `PENDING` while the wallet answers, then `SETTLED`, or `UNPAID` when the wallet refused the loss (never retried or carried). |
| **`TRANSIT`, `COVERAGE`** | The two cargo characteristics, 0–1,000, neutral 500, derived from the cargo services: `TRANSIT` (how fast goods arrive) moves the revenue, `COVERAGE` (how well the offer fits shippers) the captured demand, each by up to ±10 %. |
| **Passenger demand penalty** | 0 to 400 basis points off a player's weekly passenger demand for their specialised cargo services, from the next game day; after the characteristic bonuses, floored (round 13). |
| **Staff perks** | A player's research totals in Staff: a hiring discount and a training discount (percent, floored) and a manager cover bonus on the 40 workers a manager covers (round 13). |
| **Tax per flight** | Whole CASH an airport charges per flight, derived by World: `500 + yearlyPassengers / 20,000` by default ([ADR 0014](docs/adr/0014-airport-markets-and-home-hubs.md)). |

---

## 4. Service internal structure (hexagonal)

Every service follows exactly this package layout. Replace `<ctx>` with the context's base
package (`auth-service` uses `com.airlinemanager.auth` for the Identity context). The reference
implementation is `services/auth-service`: copy its shape.

```
com.airlinemanager.<ctx>
├── domain                     # Pure Java. The heart. No framework imports.
│   ├── model                  # Aggregates, entities, value objects, domain services
│   ├── event                  # Domain events (immutable records implementing DomainEvent)
│   └── exception              # Domain exceptions (extend DomainException)
├── application                # Use cases. Orchestrates domain + ports. Owns transactions.
│   ├── port
│   │   ├── in                 # Use case interfaces + command/query records
│   │   └── out                # Interfaces the app needs: repositories, hashers, clocks, publisher
│   └── service                # Use case implementations (@Transactional lives here)
├── adapter
│   ├── in
│   │   ├── web                # REST controllers, request/response DTOs, exception → ProblemDetail
│   │   └── messaging          # Kafka listeners → call input ports (idempotent)
│   └── out
│       ├── persistence        # JPA entities, Spring Data repos, mappers, repository adapters
│       ├── messaging          # Outbox writer (implements DomainEventPublisher port)
│       └── <other>            # e.g. security (BCrypt, JWT), http clients (with ACL mapping)
└── config                     # Spring @Configuration wiring, properties
```

Dependency direction (enforced):

```
adapter.in ──► application.port.in ◄── application.service ──► application.port.out ◄── adapter.out
                                              │
                                              ▼
                                            domain
```

- `domain` depends on nothing (except `libs/domain-core`).
- `application` depends on `domain`. Spring usage limited to `@Service`-free classes plus
  `@Transactional` (pragmatic exception). Prefer wiring beans in `config`.
- `adapter` depends on `application` (ports) and `domain` (to map). Adapters never call each other.
- `config` may depend on everything.

### Shared libraries (`libs/`)

| Module | Contents | Rule |
|---|---|---|
| `libs/domain-core` | `AggregateRoot`, `DomainEvent`, `DomainException`, `DomainEventPublisher` (shared output port), `Preconditions` | Pure Java. No Spring. Tiny. Grows only by ADR. |
| `libs/outbox` | JPA entities `OutboxEventEntity` and `ProcessedEventEntity`, `OutboxWriter`, `OutboxRelay` + scheduler, `EventEnvelope`, `ProcessedEventStore` (inbox), `AdvisoryLocks` (transaction-scoped PostgreSQL advisory locks), Spring Boot auto-configuration | Infrastructure only. Never holds domain types of a context. Each service writes its own `OutboxDomainEventPublisher` in `adapter.out.messaging` that maps its domain events to `OutboxMessage`s. |
| `libs/job-lease` | `JobLeases` (`tryAcquire` / `release` on the `job_lease` table), `JobSchedules` (lease duration, jittered initial delay), Spring Boot auto-configuration | Infrastructure only. Used by services with scheduled jobs (network, fleet); each adds the `job_lease` table in its own migration ([ADR 0019](docs/adr/0019-database-coordination-and-job-leases.md)). |

There is **no** shared "common domain model" across contexts. If two contexts both need
`Money`, each defines its own, or it is promoted to `domain-core` via ADR as a shared kernel.

---

## 5. Tactical DDD rules

### Aggregates
- Extend `AggregateRoot<ID>`. Constructors are private; creation goes through a static factory
  that enforces invariants and records a creation event (`UserAccount.register(...)`).
- Rehydration from persistence uses a separate static `restore(...)` method that does **not**
  record events.
- State changes happen only through intention-revealing methods (`wallet.debit(...)`, never
  `setBalance`). No public setters.
- Methods record events with `registerEvent(...)`. The application service pulls them via
  `pullDomainEvents()` after saving and hands them to `DomainEventPublisher`.
- Reference other aggregates **by id only** (`PlayerId`, not `Player`).
- Keep aggregates small. If an aggregate needs to load thousands of children, split it.
- Concurrency control is **pessimistic** ([ADR 0001](docs/adr/0001-pessimistic-locking.md)):
  no `version` column, no `@Version`. A use case that changes an existing aggregate loads it with
  `PESSIMISTIC_WRITE` (`SELECT … FOR UPDATE`); creating something that must be unique takes a
  transaction-scoped advisory lock on the unique value before checking it
  (`AdvisoryLocks.lockForTransaction`), with locks always taken in a fixed order.

### Concurrency on several replicas ([ADR 0019](docs/adr/0019-database-coordination-and-job-leases.md))
Every service may run as many replicas. These rules hold for all code:

- **R1. Coordination lives in the database only.** Existing row → `SELECT … FOR UPDATE`; row that
  does not exist yet (uniqueness, first insert) → `pg_advisory_xact_lock` (or a unique index with
  `INSERT … ON CONFLICT` where that is enough); claiming work rows → `FOR UPDATE SKIP LOCKED`;
  compare-and-set → conditional `UPDATE … WHERE`. Never `synchronized`, `java.util.concurrent.locks`,
  in-memory shared state, `@Version`, session-level `pg_advisory_lock`, or a job without a lease.
- **R2. No network call inside a database transaction.** HTTP clients, `KafkaTemplate` and every
  `@RemoteCall` port are called first, outside; then a short transaction. Work after a commit is a
  callback with its own mini transaction.
- **R3. Retries are bounded and spread out**: attempts, exponential backoff with jitter, a maximum,
  then a visible terminal state (outbox `DEAD`, Kafka DLT).
- **R4. A mini transaction does one thing**, takes locks in the documented order, and is short.
  State the lock order in the Javadoc of the class that takes more than one lock.
- **Scheduled jobs** take a lease first (`libs/job-lease`: `JobLeases.tryAcquire(name, min(2 ×
  interval, 5 min))`), then work in mini transactions that claim with `FOR UPDATE SKIP LOCKED`
  (batches of at most 25), then `release` in `finally`. They are registered with a jittered initial
  delay (`JobSchedules.jitteredInitialDelay`). The domain re-checks every claimed row.
- **Every connection** has `lock_timeout = 5s`, `statement_timeout = 30s`,
  `idle_in_transaction_session_timeout = 30s` (Hikari `connection-init-sql`). A lock or statement
  timeout becomes HTTP 503 `system.busy` with `Retry-After`, and a retry (then DLT) for Kafka
  listeners.
- The lock inventory (every lock site, what it protects and why) and the jobs table are in ADR 0019
  (up to date through round 8: research, banking, the fleet unlock replica and the operations study
  discounts); add a row when you add a lock or a job.

### Value objects
- Java `record`s, validated in the compact constructor, immutable, no identity.
  Examples: `Username`, `EmailAddress`, `Money(Currency, long minorUnits)`, `IataCode`, `Rank`.
- Never pass raw `String`/`long` for domain concepts across the application boundary.
- Money is `long` minor units (or `BigDecimal` with fixed scale). **Never `double`.** Game
  currencies have no fractions, so the Wallet context's `Money(Currency, long amount)` counts
  whole units ([ADR 0003](docs/adr/0003-wallet-context.md)).

### Domain events
- Past-tense records implementing `DomainEvent`: `eventId`, `occurredAt`, plus payload.
- They describe facts inside the context. The outbox adapter maps them to the integration
  event envelope (section 7). Do not leak internal fields (password hash, etc.).

### Domain exceptions
- Extend `DomainException` with a stable `code()` (e.g. `identity.username_taken`).
- `adapter.in.web` maps them to RFC 9457 `ProblemDetail` with the code in a `code` property.
- Never throw `ResponseStatusException` or any HTTP type from `domain` or `application`.

### Application services
- One class per use case (`RegisterUserService implements RegisterUserUseCase`).
- Pattern: load aggregate → call domain method → save → publish pulled events. All in one
  `@Transactional` method. That transaction includes the outbox insert.
- Commands and queries are separate input ports (CQS). Queries may bypass aggregates and read
  from a dedicated read port.

---

## 6. The Home screen (CQRS read model)

**Goal:** one fast call, `GET /api/home/me`, returns everything the Home screen needs for the
logged-in player. Same response shape for everyone; values differ.

### home-view-service
- Schema `home_view`, consumer group `home-view-service`, port 8084. Owns table
  `home_dashboard(player_id PK, display_name, avatar_url, rank, player_event_at, cash, credits,
  prestige, research_points, wallet_event_at, updated_at)` plus `processed_event` (inbox) and
  `outbox_event` (mapped by the outbox library; this service publishes nothing). Routes live in
  `home_route(route_id PK, player_id, from_iata, to_iata, from_lat, from_lon, to_lat, to_lon,
  event_at)` (index on `player_id`), one row per open route, plus tombstones of closed routes in
  `home_route_closed(route_id PK, player_id, event_at)` ([ADR 0009](docs/adr/0009-home-routes-projection.md)).
  Fleet counters live in `home_fleet(player_id PK, aircraft_count, unassigned_count, event_at)`,
  one row per player from its first fleet event, changed once per `eventId` and clamped to
  `0 <= unassigned_count <= aircraft_count` ([ADR 0012](docs/adr/0012-runway-category-and-home-fleet.md));
  round 6 adds `on_order` (paid aircraft still in delivery, never below 0; ADR 0020).
  Hubs live in `home_hub(hub_id PK, player_id, iata, latitude, longitude, event_at)` (index on
  `player_id, event_at`), one row per opened hub ([ADR 0014](docs/adr/0014-airport-markets-and-home-hubs.md)).
  The last daily result lives in `home_operations(player_id PK, game_day, revenue, costs, profit,
  unpaid, event_at)`, one row per player from their first `operations.DailyResultSettled` or
  `operations.DailyResultUnpaid`; only the latest game day is kept (an older day is ignored)
  ([ADR 0023](docs/adr/0023-operations-upstream-and-home.md)).
  Columns for airline and badges arrive in later migrations, with the contexts that feed them.
- Kafka listeners consume `player.*` and `wallet.*` events (later `network.*`) and **upsert** the
  row. Each handler is idempotent (inbox check) and order-tolerant: per source it stores the
  `occurredAt` of the last applied event (`player_event_at`, `wallet_event_at`) and ignores an
  event that occurred earlier. No aggregate version is needed (ADR 0001: no `version` columns).
  Events of one aggregate already arrive in order (same key, same partition); the check guards
  against replays and redeliveries.
- Player and wallet events of the same player are consumed in parallel and may arrive before the
  row exists, so each handler takes a transaction-scoped advisory lock on the player id
  (`AdvisoryLocks`) before loading or creating the row.
- Until the first event creates the row, `GET /api/home/me` answers `404` with code
  `home.not_ready`; the frontend retries briefly. A section whose source has sent nothing yet is
  `null` in the response.
- Game time is not stored: the service caches the clock settings from `world.GameWorldStarted`
  in a one-row `game_clock` table and computes `gameTime` at read time; no call to `world-service`
  ([ADR 0005](docs/adr/0005-world-context.md)).
- The `playerId` comes **only from the validated JWT** (`sub` claim), never from a path or
  query param. A player can never read another player's dashboard.

### Response contract (v1)

```json
{
  "player":   { "id": "…", "displayName": "Anubhav Patra", "avatarUrl": "…", "rank": 3 },
  "airline":  { "name": "…", "hubIata": "DXB" },
  "wallet":   { "cash": 51003523, "credits": 1, "prestige": 2800, "researchPoints": 26200000 },
  "gameTime": { "now": "2066-09-12T05:26:00Z", "speed": 60 },
  "routes":   [ { "id": "…", "from": "DXB", "to": "LHR", "fromLat": 0, "fromLon": 0, "toLat": 0, "toLon": 0 } ],
  "fleet":    { "aircraft": 3, "unassigned": 1, "onOrder": 0 },
  "hubs":     [ { "hubId": "…", "iata": "DXB", "latitude": 25.2528, "longitude": 55.3644 } ],
  "badges":   { "tasks": 1, "research": 1, "lottery": 1, "stock": 1 },
  "operations": { "gameDay": "2066-09-11", "revenue": 120500, "costs": 98250, "profit": 22250, "unpaid": false,
                  "lastSevenDays": [ { "gameDay": "2066-09-11", "profit": 22250, "structuralProfit": 20435 } ] },
  "standing": { "stars": 2, "tier": "REGIONAL", "sevenDayAverage": 20435, "gameDay": "2066-09-11",
                "position": 3, "players": 12, "positions": [ { "gameDay": "2066-09-10", "position": 3 } ] }
}
```

The shape never changes between players or phases. Until their source context exists:
`airline` and `gameTime` are `null`, `routes` is `[]`, every badge is `0`. `player` and `wallet`
are `null` until their first event is projected. `fleet` was added to v1 as an additive field
([ADR 0012](docs/adr/0012-runway-category-and-home-fleet.md)): `null` until the player's first
fleet event, then the aircraft count and how many of them are on no route. `fleet.onOrder` was added
in round 6 as an additive field (ADR 0020): aircraft paid for and still in delivery; the frontend
treats a missing field as 0 and shows it only when above 0 ([ADR 0022](docs/adr/0022-frontend-delivery-sale-calendar.md)). `hubs` was added to v1 as
an additive field ([ADR 0014](docs/adr/0014-airport-markets-and-home-hubs.md)): `[]` until the
player's first `network.HubOpened`, then the opened hubs in the order they were opened; the frontend
reads `[]` as "choose your first hub". `airline` stays `null`.
`operations` was added to v1 in round 7 as an additive field
([ADR 0023](docs/adr/0023-operations-upstream-and-home.md)): `null` until the player's first daily
result, then the latest settled or unpaid game day of the Operations context: `gameDay` (ISO date),
`revenue`, `costs` and `profit` (whole CASH) and `unpaid` (boolean). On an unpaid day
(`operations.DailyResultUnpaid`, the wallet could not take the loss) `unpaid` is `true`, `profit` is
minus the amount owed and `revenue` and `costs` are `null` (the event does not carry them); a later
settled day clears the flag.
Round 9 ([ADR 0031](docs/adr/0031-operations-banking-home-progression-upstream.md), additive, still v1):
`operations.lastSevenDays` lists the stored days of the seven game days ending at `gameDay`, oldest first
(missing days are absent): `gameDay`, `profit` (an unpaid day: the event's `profit`, else minus the
amount) and `structuralProfit` (`null` for events of round 7/8). An unpaid day whose event carries
`profit`, `revenue` and `costs` shows them instead of `null`. `standing` is `null` until the player's
first progression event; then `stars`, `tier`, `sevenDayAverage` and `gameDay` of the newest
`progression.StarsChanged`; `position` and `players` of the newest `progression.RankRecorded` (`null`
before the first one); `positions` = the last seven ranked game days, oldest first.

### Consistency trade-off
The dashboard is eventually consistent (typically < 1 s). Screens that must be authoritative
(e.g. a purchase confirmation) call the owning service directly. The frontend may apply
optimistic updates after a successful command.

### Frontend (frontend/web)

Feature-sliced layout. The page is composed of dumb widgets fed by one hook:

```
src/
├── main.tsx             # the one QueryClient + QueryClientProvider, BrowserRouter (react-router-dom v7, declarative mode, ADR 0007)
├── app/                 # App shell: auth guard + routes (/ Home, /profile, /network, /network/new, /hubs, /fleet, /operations, /research, /bank, /standing, /staff, /services (round 11), /cargo (round 13), * → /), clears the query cache on log in / out, global styles
├── shared/
│   ├── api/httpClient.ts     # httpGet/httpPost/httpPut(path, …, zodSchema), httpDelete: attaches JWT, ProblemDetail → ApiError, body parsed by the schema; the base URL is read through a function (round 10 seam, ADR 0034)
│   ├── api/testing.ts        # setApiBaseUrlForTests(url) for the Pact tests only; never imported by app code (round 10, ADR 0034)
│   ├── api/ApiError.ts       # ApiError (status + stable code + the ProblemDetail's other members as `properties`, round 9), ApiContractError (2xx body fails its schema)
│   ├── query/queryClient.ts  # createQueryClient (retry rule, back-off, STALE_TIME per kind of data), useRetryRule
│   ├── query/usePollUntilSettled.ts # the one polling rule (refetchInterval + stop condition + timeout), DEFAULT_POLL
│   ├── testing/              # renderWithClient / renderHookWithClient (fresh QueryClient per test), vitest setup
│   ├── testing/pact/webPact.ts # Pact consumer `web` helpers: webPact(provider), fixed player uuid, bearer matcher, provider-state names, problem bodies, useMockServer (round 10, ADR 0034)
│   ├── auth/session.ts       # token in sessionStorage
│   ├── routing/paths.ts      # every client-side path
│   ├── lib/                  # format (grouped and compact numbers), initials, useClock (useNow, useWakeAt), useDebouncedValue (round 8)
│   └── ui/                   # generic components (Badge, IconButton, IconLink with optional caption and the badge in its name, Counter, RankStars, Dialog)
└── features/
    ├── auth/                 # login/register (api/authApi.ts schema, model/useAuthentication.ts mutation)
    ├── home/
    │   ├── api/homeApi.ts         # GET /api/home/me, zod schema of the v1 contract (+ additive `fleet` with `onOrder`, `hubs`, `operations` with `lastSevenDays`, `standing`; round 9 fields all nullable)
    │   ├── model/queryKeys.ts     # homeKeys (others invalidate homeKeys.all after a write Home shows)
    │   ├── model/useHomeDashboard.ts   # useQuery; re-reads while home.not_ready / partial / not yet fresh, then stops
    │   ├── model/recentProfile.ts # optimistic overlay of a just-saved profile
    │   ├── model/routeExpectation.ts   # route changes Home waits for after Network (ADR 0010)
    │   ├── model/dailyProfit.ts   # the profit chip from `operations` (hidden when null; gain, loss, unpaid), ADR 0024
    │   ├── model/standing.ts      # round 9: ranking text and 7-day trend from `standing`, strip points from `lastSevenDays` (ADR 0032)
    │   ├── model/crisis.ts        # round 11, ADR 0040: shouldShowCrisisCard (sevenDayAverage < 0), five tips with their pages, session dismissal (sessionStorage in try/catch)
    │   ├── ui/HomePage.tsx        # layout only: same for every account
    │   ├── ui/PlayerBadge.tsx     # links to /profile
    │   ├── ui/CurrencyBar.tsx
    │   ├── ui/GameClock.tsx       # ticks locally from gameTime.now × speed
    │   ├── ui/RouteGlobe.tsx      # arcs, airport dots, IATA labels; faces the network
    │   ├── ui/globeGeometry.ts    # pure orthographic projection, great-circle arcs
    │   ├── ui/FirstHubCallToAction.tsx # "Choose your first hub (free)" when `hubs` is [] (missing = unknown)
    │   ├── ui/DailyProfitChip.tsx # last game day's profit, green / red, "Unpaid" warning; links to /operations
    │   ├── ui/StandingWidget.tsx  # round 9: stars and tier badge ("no stars yet"), position with trend arrow, 7-day structural profit strip; links to /standing
    │   ├── ui/CrisisCard.tsx      # round 11: advice on a negative seven-day average, links to Operations, Bank, Staff, Research, Services; dismissible for the session
    │   └── ui/ActionDock.tsx      # Network, Hubs, Fleet (live, caption "3 · 1 idle · 2 on order"), Operations, Research (badge), Bank, Standing, Staff (round 10), Services (round 11) and Cargo (round 13); hangar, HQ, ... disabled
    ├── profile/
    │   ├── api/profileApi.ts      # GET /api/players/me, PUT /api/players/me/profile
    │   ├── model/queryKeys.ts     # profileKeys
    │   ├── model/profileRules.ts  # client copy of DisplayName / AvatarUrl rules
    │   ├── model/useProfile.ts    # useQuery (retry on player.not_found), useMutation save
    │   └── ui/ProfilePage.tsx     # form, avatar preview, read-only rank stars
    ├── network/                   # ADR 0010, hubs / audits / quotes ADR 0016
    │   ├── api/networkApi.ts      # /api/network/routes (+ /quote), /hubs (+ /quote), /audits
    │   ├── api/worldApi.ts        # /api/world/airports?q=, /airports/{iata}, /continents, /continents/{c}/countries, /countries/{c}/airports
    │   ├── model/queryKeys.ts     # networkKeys (routes, hubs, audits), networkMutations, worldKeys
    │   ├── model/useNetwork.ts    # list, open (202 + polling), close; changes for Home
    │   ├── model/useHubs.ts       # list, buy (202; pending hubs polled through the list until settled)
    │   ├── model/useAirportBrowser.ts  # continent → country → airports, cached reference data
    │   ├── model/useQuotes.ts     # one cached server quote per airport row (hub or route), 4 in flight
    │   ├── model/market.ts        # row availability (own hub, < 100 km, already flown), sorting
    │   ├── model/useAudit.ts      # past audits of a pair, request (202 + polling)
    │   ├── model/useRouteOpening.ts    # open from the route flow (202 + polling)
    │   ├── model/useRouteList.ts  # the shared route list, pairs already flown
    │   ├── model/useAirportSearch.ts   # debounced search-as-you-type (retired form only)
    │   ├── model/messages.ts      # every network / world error code and cancel reason in plain words
    │   ├── ui/NetworkPage.tsx     # route list + close; links to /network/new or "You need a hub first"
    │   ├── ui/NewRoutePage.tsx    # route flow: hub picker, AirportBrowser, RouteDetailPanel
    │   ├── ui/HubsPage.tsx        # hub list, first hub / buy another hub
    │   ├── ui/AirportBrowser.tsx  # shared widget, hub or route mode: breadcrumbs, tiles, airport table
    │   ├── ui/RouteDetailPanel.tsx, AuditPanel.tsx, OpenRoutePanel.tsx   # facts, paid audit, net vs gross price
    │   ├── ui/HubList.tsx, BuyHubPanel.tsx, NeedHubNotice.tsx, TrafficStars.tsx
    │   ├── ui/NewRouteForm.tsx, AirportPicker.tsx   # retired free-text form (ADR 0016), no longer mounted
    │   ├── ui/RouteList.tsx       # status badges, cancel reasons, confirmed Close
    │   └── testing/fixtures.ts    # test data for the network tests only
    ├── fleet/                     # ADR 0013, round 6 ADR 0022, round 11 ADR 0040, round 13 ADR 0046
    │   ├── api/fleetApi.ts        # /api/fleet/models?routeId=, /aircraft (buy, list, get, cabin, assignment, checks, sale-quote, sale, schedule), /orders/quote, /orders (POST 202), /orders/{id} (round 11)
    │   ├── model/cabinRules.ts    # client copy of the 1:2:3 cabin rule, slider clamping
    │   ├── model/freighter.ts     # round 13: freighter = cargoTonnes > 0, tonnes in words, the all-zero cabin it is ordered with (catalogue, BuyForm and FleetList show tonnes instead of seats)
    │   ├── model/queryKeys.ts     # fleetKeys (list, detail, delivery, schedule, sale-quote), orderKeys (quote, poll; round 11), fleetMutations
    │   ├── model/useFleet.ts      # list (no SOLD), buy (202 + polling until paid), delivery polling once due, assign, unassign, cabin, checks, sell, schedule
    │   ├── model/schedule.ts      # pure weekly calendar rules: 15-min snapping, overlap modulo the week, fill, utilisation, day segments
    │   ├── model/delivery.ts      # pure countdown text, "due", next due instant
    │   ├── model/useClock.ts      # useNow (ticking clock for a countdown), useWakeAt (one re-render at an instant); no reads
    │   ├── model/useSaleQuote.ts  # GET sale-quote while the sell dialog is open, re-quote
    │   ├── model/orders.ts        # round 11: pure quantity bounds 1..10, discount bp as "4.5 %", order stop condition (COMPLETED / REJECTED / TIMED_OUT), progress and status words
    │   ├── model/useOrderQuote.ts # round 11: debounced quote for quantity > 1
    │   ├── model/useAircraftOrder.ts # round 11: usePlaceOrder (POST /orders, 202), useFollowOrder (polled until settled, PAID keeps polling; fleet list and Home invalidated as aircraft are created)
    │   ├── model/useAircraftSchedule.ts # GET aircraft for the calendar (departures, roundTripMinutes)
    │   ├── model/useCatalogue.ts  # models, optionally for one route (fits, maxWeeklyRotations)
    │   ├── model/useActiveRoutes.ts    # ACTIVE routes: the network route list (networkKeys) with select
    │   ├── model/messages.ts      # every fleet.* code, cancel reasons, wear, age, haul in plain words; lockedModelText (round 8)
    │   ├── ui/FleetPage.tsx       # owns the hooks; fleet list, catalogue, dialogs
    │   ├── ui/Catalogue.tsx       # route picker, fit filter, model cards; locked models: lock, research by name, link, Buy disabled (ADR 0029)
    │   ├── ui/BuyForm.tsx, CabinForm.tsx, CabinSliders.tsx   # seats per class, space left; BuyForm: number of aircraft 1..10 and the quote (round 11)
    │   ├── ui/OrderStatus.tsx     # round 11: an order's status line (progress, end state, still processing); mounted only while an order is followed
    │   ├── ui/AssignForm.tsx      # route picker + weekly rotations stepper (capped)
    │   ├── ui/FleetList.tsx, WearBar.tsx   # status, wear (bar + text), age band, utilisation, actions (disabled with a reason while IN_DELIVERY)
    │   ├── ui/DeliveryCountdown.tsx, UtilisationMeter.tsx   # "Arrives in 9:58"; share of the week with the 90 % marker
    │   ├── ui/SellForm.tsx        # quote (value, parts value, age band, wear), sells for exactly the value shown
    │   ├── ui/ScheduleEditor.tsx  # 7 × 24 calendar: hour buttons (one tab stop, arrow keys), round-trip blocks, fill, save
    │   ├── ui/Dialog.tsx          # re-exports shared/ui/Dialog (modal: focus in/out, Tab trap, Esc; `wide` for the calendar)
    │   └── testing/fixtures.ts    # test data for the fleet tests only
    ├── operations/                # ADR 0024 (round 7), round 9 ADR 0032, round 12 ADR 0043
    │   ├── api/operationsApi.ts   # /api/operations/routes (+ /{id}, /{id}/fares, /{id}/simulations), /audits, /studies/{id}, /results?days= (+ loanCharges, structuralProfit), /characteristics (+ services, training (round 12)), PUT /spending, /forecast (round 12)
    │   ├── model/queryKeys.ts     # operationsKeys (routes, studies, results, characteristics), operationsMutations, forecastKeys (round 12)
    │   ├── model/offerLevel.ts    # pure: offer above demand / healthy (≤ 10 % unmet) / demand unmet, bar shares
    │   ├── model/fares.ts         # pure: bounds ref/2 .. 2×ref, draft errors, cooldown in game time, game ↔ real time
    │   ├── model/messages.ts, profit.ts   # every operations.* code, study and result statuses; signed amounts, tone
    │   ├── model/fees.ts          # pure: study fee with the research discount (round 8, ADR 0029)
    │   ├── model/characteristics.ts    # pure (round 9): names, value colour band, bonus in words, research share, spending checks, cooldown text
    │   ├── model/useOperations.ts # markets, results (read models), set fares (writes answer, routes stale), Home's game clock
    │   ├── model/useStudies.ts    # simulation / audit (202), polled per id until COMPLETED or CANCELLED; Home invalidated
    │   ├── model/useCharacteristics.ts # characteristics read model (refetch on focus), spending change (answer cached; route markets invalidated)
    │   ├── model/forecast.ts      # pure (round 12): the five columns, day labels relative to the game day, the market-loan estimate (the judging day, else the latest estimate)
    │   ├── model/useForecast.ts   # round 12: the structural forecast (read-only, refetch on focus); shown on /bank
    │   ├── ui/OperationsPage.tsx  # owns the hooks; route cards, legend, results
    │   ├── ui/RouteMarketCard.tsx, OfferDemandChart.tsx   # figures, per-class demand vs seats bars with the level in words
    │   ├── ui/FaresForm.tsx, StudyPanel.tsx   # bounded inputs + Save (locked during cooldown); paid studies with confirm, result, age, struck base fee and discount
    │   ├── ui/CharacteristicsPanel.tsx # six values with colour, bonus and research share, the services part (round 11) and the training part (round 12) when present; spending level −500..+500 with the cooldown in game time
    │   ├── ui/ForecastTable.tsx   # round 12: four days × five columns, the settled day marked Actual, empty state without a game day
    │   ├── ui/ResultsTable.tsx    # 7 game days, status, loan charges and structural profit when present, payroll when present (round 10), the structural profit note, expandable per-route lines
    │   └── testing/fixtures.ts    # test data for the operations tests only
    ├── wallet/                    # round 8, ADR 0029
    │   ├── api/walletApi.ts       # GET /api/wallets/me (cash, credits, prestige, researchPoints), /me/summary (round 13, pact only)
    │   ├── model/queryKeys.ts     # walletKeys; invalidateWallet = walletKeys.all + homeKeys.all
    │   ├── model/useWallet.ts     # the balances, or null
    │   └── model/cashFlow.ts      # round 10, ADR 0037: cash-flow category enum (unknown → other) and labels, `staff` → "Staff", `cargo` → "Cargo" (round 13); no cash-flow page yet
    ├── research/                  # round 8, ADR 0029
    │   ├── api/researchApi.ts     # /api/research (+ /{id}, /{id}/start), /research/lab (+ /conversions, /conversions/{id}); RESEARCH_ERRORS
    │   ├── model/queryKeys.ts     # researchKeys (overview, item poll, lab terms, conversion poll), researchMutations
    │   ├── model/status.ts        # pure: status → label and tone, active / settled, track names, tree grouping
    │   ├── model/prerequisites.ts, effects.ts   # pure: prerequisites by name (missing ones first), effects in words (round 13: cargo service unlocks and staff perks, ADR 0046)
    │   ├── model/time.ts          # pure: durations, countdown text, poll phase (payment / countdown / completion)
    │   ├── model/lab.ts           # pure: expected cash floor(rp × rate / 1000), draft checks, stop condition
    │   ├── model/messages.ts      # every research.* code, conversion cancel reasons
    │   ├── model/useResearch.ts   # overview, start (202), active research polled by phase; wallet invalidated
    │   ├── model/useLab.ts        # Lab terms, conversion (202), polled until COMPLETED / CANCELLED
    │   ├── model/useResearchNames.ts   # research names from researchKeys.overview(), for bank and fleet locks
    │   ├── ui/ResearchPage.tsx    # owns the hooks; profile, active research, tree by track and level, Lab
    │   ├── ui/ResearchItemCard.tsx, StartResearchForm.tsx, ResearchCountdown.tsx, LabPanel.tsx
    │   └── testing/fixtures.ts
    ├── banking/                   # round 8, ADR 0029; round 12 ADR 0043
    │   ├── api/bankingApi.ts      # /api/banking/banks, /quote, /loans (+ /{id}, /repayments, /repay-all, /shorten, /extend (round 10); + kind, forecast (round 12)), /rating, /market-quote, /market-loans (round 12); BANKING_ERRORS
    │   ├── model/queryKeys.ts     # bankingKeys (banks, quotes, loans list / detail / poll, rating, marketQuote (round 12)), bankingMutations
    │   ├── model/rates.ts         # pure: bp as percent, gauge position and level, sparkline points, trend
    │   ├── model/loans.ts         # pure: draft checks, shorten preview ceil(remaining / weeksLeft), extension bounds and preview (round 10), repayment preview, statuses, poll stop condition
    │   ├── model/rating.ts        # pure (round 12): rating and judgement words, score bar floor → next, capacity left, forecast parsing, market-loan draft check, loan kind and forecast words
    │   ├── model/messages.ts      # every banking.* code; extension words (round 10); market-loan codes and the 409's capacity / outstanding (round 12)
    │   ├── model/useBanks.ts, useLoanQuote.ts (debounced query), useLoans.ts (take, take market (round 12), repay, repay all, shorten, extend, polls), useLoanDetail.ts
    │   ├── model/useRating.ts, useMarketQuote.ts   # round 12: the rating read model; the debounced market quote
    │   ├── ui/BankPage.tsx        # owns the hooks; defaulted warning, banks, loan form, market loans (round 12), loans, shorten and extend dialogs
    │   ├── ui/BankCard.tsx, RateGauge.tsx (meter + sparkline), LoanForm.tsx, LoanCard.tsx (+ kind and forecast, round 12), ShortenForm.tsx, ExtendForm.tsx (round 10)
    │   ├── ui/RatingCard.tsx, MarketLoanForm.tsx   # round 12: rating, score meter, capacity, pending forecast, judgements; bank, amount, term and the forecast prefilled with the today + 8 estimate, live quote
    │   └── testing/fixtures.ts
    ├── progression/               # round 9, ADR 0032
    │   ├── api/progressionApi.ts  # /api/progression/standing, /ranking?tier=&page=, /characteristic-points (GET, POST); PROGRESSION_ERRORS
    │   ├── model/queryKeys.ts     # progressionKeys (standing, ranking by tier and page, points), progressionMutations
    │   ├── model/stars.ts         # pure: "no stars yet", star and tier labels, tier of a star count, next threshold text
    │   ├── model/trend.ts         # pure: trend arrow from position and previous position, Home's previous position, ordinals
    │   ├── model/strip.ts         # pure: 7-day strip scaling (zero line, bars, markers, missing days) and its text alternative
    │   ├── model/ranking.ts       # pure: page count and navigation, own row on the page / pinned / none
    │   ├── model/points.ts        # pure: allocation checks (step 10, pool, cap 300), most allocatable, cap share
    │   ├── model/messages.ts      # every progression.* code
    │   ├── model/useProgression.ts # standing, ranking page (previous kept while loading), points; allocate (points, characteristics, Home invalidated)
    │   ├── ui/StandingPage.tsx    # owns the hooks; stars and seven days, ranking, research points
    │   ├── ui/RankingTable.tsx    # tier filter, pages of 50, own row highlighted or pinned, displayName only
    │   ├── ui/PointsPanel.tsx     # pool, five totals against the cap, allocate form + confirm dialog ("final")
    │   ├── ui/StarsBadge.tsx, ProfitStrip.tsx   # shared with Home
    │   └── testing/fixtures.ts
    ├── staff/                     # round 10, ADR 0037; round 12 ADR 0043; round 13 ADR 0046
    │   ├── api/staffApi.ts        # /api/staff (GET; + levels, training, managers, new wages (round 12)), /staff/hiring (POST 202), /staff/hiring/{requestId}, /staff/retirement (POST 200), /staff/training (POST 202), /staff/training/{requestId} (round 12); STAFF_ERRORS
    │   ├── model/queryKeys.ts     # staffKeys (overview, hiring poll, training poll (round 12)), staffMutations (hire, retire, train)
    │   ├── model/workforce.ts     # pure: saved per day if all were permanent, agency share, hire / retire bounds, cost, hiring stop condition and words, empty workforce
    │   ├── model/messages.ts      # every staff.* code
    │   ├── model/useStaff.ts      # read model; hire (202) polled until HIRED / REJECTED / TIMED_OUT (also a pendingHiring on reload); retire (200); staff, Home and wallet invalidated
    │   ├── model/training.ts      # pure (round 12): area and step names, eligible workers per step, cost preview, draft check, gauge progress and words, level totals, managers coverage and warning, training stop condition and words
    │   ├── model/useTraining.ts   # round 12: train (202) polled until TRAINED / REJECTED / TIMED_OUT (also training.pending on reload); staff, wallet and Home invalidated, characteristics when TRAINED
    │   ├── ui/StaffPage.tsx       # owns the hooks; workforce, hiring status, hire, training and managers (round 12) and retire sections, empty state before the first asset
    │   ├── ui/WorkforcePanel.tsx (+ levels, round 12; research perks, round 13), HireForm.tsx (number + slider, confirm dialog), RetireForm.tsx
    │   ├── ui/TrainingAreas.tsx, TrainForm.tsx, ManagersPanel.tsx   # round 12: four areas with counts and three gauge meters, points; area / step / workers with the cost and a confirm dialog; coverage, saving, over-ratio warning
    │   └── testing/fixtures.ts
    ├── services/                  # round 11, ADR 0040 (operations' services endpoints)
    │   ├── api/servicesApi.ts     # /api/operations/services (GET), /services/catalogue (GET), PUT /services/{serviceId}; SERVICES_ERRORS
    │   ├── model/queryKeys.ts     # servicesKeys (overview, catalogue), servicesMutations (change)
    │   ├── model/rules.ts         # pure: labels, the five settings, ±2 locks, per-setting effect preview from the catalogue, pending and cooldown text, grouping
    │   ├── model/messages.ts      # the four operations.* codes of services; the 409's changeableAt
    │   ├── model/useServices.ts   # read model, static catalogue, change (answer cached; characteristics and Home invalidated)
    │   ├── ui/ServicesPage.tsx    # owns the hooks; today's totals, three groups
    │   ├── ui/ServiceControl.tsx  # one service (shared with /cargo): radio group −2..+2 with previews, locks with a Research link, pending, cooldown in game time, Apply
    │   └── testing/fixtures.ts
    └── cargo/                     # round 13, ADR 0046
        ├── api/cargoApi.ts        # /api/cargo (GET), PUT /cargo/routes/{routeId}/rate, /cargo/services (GET), PUT /cargo/services/{serviceId}, /cargo/results?days=; CARGO_ERRORS
        ├── model/queryKeys.ts     # cargoKeys (overview, services, results), cargoMutations (setRate, changeService)
        ├── model/rules.ts         # pure: labels, distance bands, rate range, demand / tonnes / revenue preview at a rate, setting effects, cost per tonne, passenger-demand penalty words
        ├── model/messages.ts      # every cargo.* code, the cooldown 409s' changeableAt, day statuses
        ├── model/useCargo.ts      # read models without polling; rate and service changes (answer cached; cargo, characteristics and Home invalidated)
        ├── ui/CargoPage.tsx       # owns the hooks; locked card with a Research link, else summary, markets, services (shared ServiceControl), results
        ├── ui/CargoSummary.tsx, CargoRoutes.tsx, CargoResultsTable.tsx   # TRANSIT and COVERAGE meters and the penalty warning; market per route; last cargo days
        ├── ui/RateForm.tsx        # rate within the range, live preview, cooldown in game time
        └── testing/fixtures.ts
```

Rules: widgets receive props, never fetch. Only `features/*/api` talks HTTP. Types for API
contracts live next to the api module and are versioned with the backend contract. Unit tests
use Vitest (`npm test`). The visual design is our own; do not copy another game's look.

### Frontend data layer (zod at the boundary, TanStack React Query)

All server state lives in one TanStack React Query cache (`QueryClientProvider` once, in
`main.tsx`); no hook keeps server data in `useState` or fetches in `useEffect`.

- **zod at the HTTP boundary.** Every response has a zod schema next to its api function, and the
  function passes it to `httpGet` / `httpPost` / `httpPut` (`httpDelete` is for 204 commands). The
  exported types are `z.infer` of the schemas; there are no hand-written copies. A 2xx body that
  fails its schema (or is not JSON) is an `ApiContractError` (an `ApiError` with code
  `client.unexpected_response` and one generic "unexpected response" message, details logged to the
  console); screens never see half-parsed data. Statuses are enums; free-text reasons
  (`cancelReason`) are strings; additive fields are `.optional()`.
- **Reads are `useQuery`, writes are `useMutation`.** Hooks in `features/*/model` own them and
  return the same state shapes widgets already take as props. A mutation writes the server's
  answer into the cache (`setQueryData`), marks the lists it changed stale with
  `refetchType: "none"` (the next mount re-reads; nothing re-reads under the player), and
  invalidates keys of other data it changed, e.g. `homeKeys.all` after any write Home shows.
  `mutationFn` always wraps the api call (`(v) => api(v)`). "Busy" flags come from
  `useMutationState` on a shared mutation key.
- **Query keys** are defined once per feature in `model/queryKeys.ts` (`<feature>Keys`): arrays,
  root first, then resource, then kind (`list`, `detail`, `quote`), then parameters, so a prefix
  invalidates everything below it. A feature that reads another's data uses that feature's key
  (Fleet's active routes are `networkKeys.routes.list()` with `select`).
- **Client defaults** (`shared/query/queryClient.ts`): retry only network errors and 5xx, at most
  twice with back-off; never a 4xx, a contract error or a mutation; no refetch on window focus
  (round 9: the standing, ranking, research points and characteristics queries opt in per query with
  `refetchOnWindowFocus: true`, [ADR 0032](docs/adr/0032-frontend-progression.md)).
  `staleTime` per kind of data (`STALE_TIME`): 0 for read models and saga-driven lists, 30 s
  profile, 60 s quotes, 5 min catalogue, Infinity for world reference data. A feature's own
  "not ready yet" retry (`home.not_ready`, `player.not_found`) goes through `useRetryRule`. The
  cache is cleared on log out and log in.
- **Polling rule.** Anything that waits for a saga (a PENDING_PAYMENT route, hub or audit, an
  aircraft whose order or check is unpaid) is polled with `usePollUntilSettled`: one query per
  id, `refetchInterval` every 1.5 s, first read one interval after the 202, stopping as soon as a
  read made since polling started is settled (the stop condition) or after 30 s ("still
  processing", with a "Check again" that restarts the clock; a one-shot timer re-renders at the
  deadline so the give-up always shows). Each read is written into the list's cache. Leaving the
  page stops it. An aircraft in delivery is not read during its countdown (a local clock ticks
  the text); once `deliveryDueAt` has passed it is polled with its own tuning (every 3 s, give up
  after 2 min, "Still arriving") until it is no longer `IN_DELIVERY`, then Home is invalidated
  (ADR 0022). The Home dashboard uses the same idea with its own stop
  condition (complete, and showing the expected route changes). Round 8 (ADR 0029): the active
  research is polled while its payment is pending, not read during its countdown, then polled
  every 3 s (give up after 2 min) until DONE; a Lab conversion until COMPLETED or CANCELLED; a
  loan until it is paid out or its repayment has settled. Each settles by invalidating the
  wallet (`invalidateWallet`: `walletKeys.all` and `homeKeys.all`). The loan quote is a
  `useQuery` keyed on a debounced draft, never a poll.
- **Tests** render through `shared/testing/render.tsx` (`renderWithClient`,
  `renderHookWithClient`): a fresh QueryClient per test, retries off. Every response schema has a
  valid and an invalid sample test; hooks are tested for invalidation after mutations and for the
  polling stop condition with fake timers.
- **Pact tests** (round 10, [ADR 0034](docs/adr/0034-frontend-pacts-and-broker.md)): each api module has a
  `<module>.pact.test.ts` (`// @vitest-environment node`) that calls the real api function against the Pact
  mock server and writes `contracts/pacts/web-<service>.json`. `npm run test:pact` (`scripts/clean-web-pacts.mjs`
  deletes the `web-*.json` files first, then `vitest.pact.config.ts` runs only `*.pact.test.ts`); `npm test`
  excludes them. Node 24 (pact-js 17 needs Node >= 22).

---

## 7. Messaging: Kafka + transactional outbox

### Why outbox
Writing to Postgres and then publishing to Kafka is a dual write: if the service crashes in
between, the database and the event stream disagree. With the outbox, the event row is
inserted **in the same database transaction** as the aggregate change. A separate relay
publishes committed rows to Kafka. Result: an event is published **if and only if** the
business change committed (at-least-once delivery).

### Outbox table (each service's own schema)

```sql
CREATE TABLE outbox_event (
    id              UUID PRIMARY KEY,           -- = eventId, used for consumer dedup
    aggregate_type  VARCHAR(100) NOT NULL,      -- e.g. 'UserAccount'
    aggregate_id    VARCHAR(100) NOT NULL,      -- Kafka message key → per-aggregate ordering
    event_type      VARCHAR(150) NOT NULL,      -- e.g. 'identity.UserRegistered'
    event_version   INT          NOT NULL,
    topic           VARCHAR(200) NOT NULL,
    payload         JSONB        NOT NULL,
    occurred_at     TIMESTAMPTZ  NOT NULL,
    published_at    TIMESTAMPTZ,
    attempts        INT          NOT NULL DEFAULT 0,
    last_error      TEXT,
    -- relay state, added by every service's V<n>__outbox_relay_state.sql (ADR 0018):
    status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING',  -- PENDING | PUBLISHED | DEAD
    next_attempt_at TIMESTAMPTZ  NOT NULL DEFAULT now(),      -- backoff: not claimed before this
    locked_until    TIMESTAMPTZ,                              -- lease of the replica sending it
    lock_token      UUID,                                     -- fencing token of that lease
    dead_at         TIMESTAMPTZ,
    CONSTRAINT ck_outbox_status CHECK (status IN ('PENDING', 'PUBLISHED', 'DEAD'))
);
CREATE INDEX ix_outbox_due ON outbox_event (next_attempt_at, occurred_at, id) WHERE status = 'PENDING';
CREATE INDEX ix_outbox_aggregate_pending ON outbox_event (aggregate_type, aggregate_id, occurred_at, id) WHERE status = 'PENDING';
CREATE INDEX ix_outbox_published ON outbox_event (published_at) WHERE status = 'PUBLISHED';
```

A new service creates the table in this final shape in its first migration.

The table is mapped by the JPA entity `OutboxEventEntity` in `libs/outbox`. Its auto-configuration
registers the package for entity scanning, so services need no `@EntityScan`. `OutboxWriter`
calls `entityManager.persist(...)` with `Propagation.MANDATORY`, so the event joins the same
persistence context and transaction as the aggregate.

### Relay (polling publisher, in `libs/outbox`; [ADR 0018](docs/adr/0018-outbox-relay-mini-transactions.md))

Every replica relays; the database keeps them apart. **No transaction is open while Kafka is
called** (rule: no network call inside a database transaction). Each step below that touches the
database is its own short mini transaction in `JpaOutboxStore` (native SQL, see section 9).
One tick, every `poll-interval × random(1.0 … 1.5)` (default 500 ms), on one thread per instance:

1. **Reap**: `PENDING` rows whose lease expired and that used all `max-attempts` → `DEAD`.
2. **Claim** (one statement, `FOR UPDATE SKIP LOCKED`): due rows (`PENDING`,
   `next_attempt_at <= now`, no live lease, attempts left) that have **no earlier `PENDING` row of
   the same aggregate**, oldest first, up to `batch-size` minus sends in flight. Each gets a lease
   (`locked_until = now + lease-duration`), the tick's `lock_token` and `attempts + 1`. Commit.
3. **Send** without a transaction: `kafkaTemplate.send(record)` (no `get()`),
   `orTimeout(send-timeout)`, result handled by a callback on a bounded executor
   (`callback-threads`), never on the Kafka producer I/O thread.
4. **Success callback**: `PUBLISHED`, `published_at = now`. **Failure callback**: retry at
   `now + backoff` or, on the last attempt, `DEAD`; `last_error` is kept. Both are fenced:
   `WHERE id = :id AND lock_token = :token AND status = 'PENDING'`. Zero rows updated = the lease
   was lost to another replica: WARN, no change.
5. A published row wakes the next tick at once (so the aggregate's next event follows quickly).
6. **Cleanup** every `cleanup-interval`: `PUBLISHED` rows older than `retention` (7 days) are
   deleted in `SKIP LOCKED` batches. `DEAD` rows are kept for a human.

Backoff after failed attempt `n`: `d = min(backoff-max, backoff-initial × multiplier^(n−1))`, wait
`d/2 + random(0 … d/2)` (defaults 2 s, ×2, 5 min, 10 attempts). Configuration keys and defaults:
`OutboxProperties` / ADR 0018; none needs setting in a service. Metrics (Micrometer):
`outbox.claimed`, `outbox.published`, `outbox.failed`, `outbox.dead`,
`outbox.pending.oldest.age.seconds`, tagged `producer`.

**Ordering**: per aggregate, events reach Kafka in `(occurred_at, id)` order: a row waiting for its
backoff holds back its aggregate's later rows (other aggregates keep flowing). A `DEAD` row stops
holding them back, so consumers may see a gap; the `DEAD` row is visible in `outbox_event`.
**Re-queue** a `DEAD` row after fixing the cause:
`UPDATE outbox_event SET status='PENDING', attempts=0, next_attempt_at=now(), dead_at=NULL WHERE id=…`.

At-least-once means duplicates are normal: if a send times out but the broker later accepts it,
the retry publishes the same `eventId` again, and a replica whose lease expired mid-send can
publish an event another replica also publishes. Consumers must de-duplicate by `eventId` (inbox
below).

Producer config: `acks=all`, `enable.idempotence=true`, `max.in.flight.requests.per.connection=5`,
`retries` high, `delivery.timeout.ms` bounded (below `lease-duration`). The outbox
auto-configuration applies `acks`, idempotence and bounded timeouts for any key a service has not
set.

**Upgrade path:** the table shape is compatible with the Debezium Outbox Event Router
(CDC on the WAL). Switch when throughput or latency needs it; no domain code changes.

### Event envelope (published language)

Kafka key = `aggregateId`. Value (JSON):

```json
{
  "eventId": "6f1c…",
  "eventType": "identity.UserRegistered",
  "eventVersion": 1,
  "aggregateType": "UserAccount",
  "aggregateId": "42",
  "occurredAt": "2026-12-11T04:14:51Z",
  "producer": "auth-service",
  "payload": { "userId": "42", "username": "pilot1", "email": "pilot1@example.com" }
}
```

Headers duplicate `eventId`, `eventType`, `eventVersion` for routing without parsing the body.

### Topics
- Naming: `<context>.<aggregate>.events.v<major>` → `identity.user.events.v1`,
  `player.player.events.v1`, `wallet.wallet.events.v1`, `world.world.events.v1`,
  `network.route.events.v1`, `network.hub.events.v1`.
- One topic per aggregate type; many event types per topic (preserves per-aggregate order).
- Wallet also accepts commands on its own topic `wallet.wallet.commands.v1` (key `playerId`):
  askers write `wallet.DebitRequested` / `wallet.CreditRequested` through their own outbox and
  read the answer, correlated by `requestId`, on `wallet.wallet.events.v1`
  ([ADR 0006](docs/adr/0006-wallet-credit-debit.md)). There is no HTTP endpoint that moves money.
  The player reads their own movements, read-only, at `GET /api/wallets/me/transactions` (keyset
  pages, newest first) and `GET /api/wallets/me/summary` (income and expenses per category over at
  most 31 days), both over `wallet_request` ([ADR 0025](docs/adr/0025-wallet-cash-flow.md)). Every
  new wallet `reason` must be added to `CashFlowCategory` in wallet-service, or it shows under `other`.
- `network.route.events.v1` (key `playerId`, not `routeId`): all of one player's route events and
  wallet answers share a partition and stay in order. Network-service sends `wallet.DebitRequested`
  (reason `route.open`) and, to refund a payment that arrived after the route was cancelled,
  `wallet.CreditRequested` (reason `route.refund`), both through its own outbox
  ([ADR 0008](docs/adr/0008-network-context.md)). Hubs and audits use the same commands with
  reasons `hub.purchase` / `hub.refund` and `route.audit` / `audit.refund`
  ([ADR 0015](docs/adr/0015-network-hubs-audits-and-pricing.md)).
- `network.hub.events.v1` (key `playerId`): all of one player's hub events in order
  ([ADR 0015](docs/adr/0015-network-hubs-audits-and-pricing.md)).
- `fleet.aircraft.events.v1` (key `playerId`): all of one player's aircraft events in order.
  Fleet-service sends `wallet.DebitRequested` (reasons `aircraft.purchase`, `aircraft.check_a`,
  `aircraft.check_d`) and `wallet.CreditRequested` (reasons `aircraft.refund` and, for a sale,
  `aircraft.sale`) through its own outbox ([ADR 0011](docs/adr/0011-fleet-context.md),
  [ADR 0020](docs/adr/0020-delivery-delay-and-selling-aircraft.md)).
- `operations.market.events.v1` (key `playerId`): fare changes. `operations.result.events.v1`
  (key `playerId`): one player's daily results in order. Operations-service sends
  `wallet.CreditRequested` (reasons `flight.revenue`, `study.refund`) and `wallet.DebitRequested`
  (reasons `flight.loss`, `route.study`) through its own outbox; a day's `requestId` is a UUID v5 of
  `operations:<playerId>:<gameDay>`, so a day is never paid twice
  ([ADR 0017](docs/adr/0017-operations-context.md)).
- `banking.loan.events.v1` (key `playerId`): all of one player's loan events in order.
  Banking-service sends `wallet.CreditRequested` (reasons `loan.disbursement`, `loan.refund`) and
  `wallet.DebitRequested` (reasons `loan.installment`, `loan.repayment`) through its own outbox; each
  `requestId` is a UUID v5 of `loan:<loanId>:disburse`, `…:installment:<n>`, `…:repay:<n>` or
  `…:refund:<requestId>` ([ADR 0027](docs/adr/0027-banking-context.md)). Since round 9 operations
  consumes `LoanDisbursed`, `LoanTermsChanged`, `LoanRepaid` and `LoanDefaulted` to charge one seventh
  of the weekly payment per game day against the structural profit ([ADR 0031](docs/adr/0031-operations-banking-home-progression-upstream.md)).
- `research.research.events.v1` (key `playerId`): all of one player's research events in order
  (`ResearchStarted`, `ResearchCompleted`). Research-service sends `wallet.CreditRequested` (reasons
  `research.budget` and `research.refund` in `RESEARCH_POINTS`, `lab.convert` in `CASH`) and
  `wallet.DebitRequested` (reasons `research.purchase` and `lab.convert` in `RESEARCH_POINTS`) through
  its own outbox; request ids are UUID v5 of `research:<playerId>:<gameDay>` (budget),
  `research:<playerId>:<researchId>[:<attempt>]` (purchase, `…:refund`) and
  `lab:<conversionId>:debit|credit|refund` ([ADR 0026](docs/adr/0026-research-context.md)).
  Consumed by banking (banks), fleet (aircraft models), operations (study discounts) and, since round 9,
  progression (`CHARACTERISTIC_POINTS`, [ADR 0030](docs/adr/0030-progression-context.md)) and, since
  round 13, cargo (`CARGO_UNLOCKED`, `CARGO_SERVICE_UNLOCK`) and staff (the staff perks, [ADR 0045](docs/adr/0045-cargo-upstream-and-staff-perks.md))
  ([ADR 0027](docs/adr/0027-banking-context.md),
  [ADR 0028](docs/adr/0028-research-upstream-unlocks-and-discounts.md)).
- `progression.standing.events.v1` (key `playerId`): one player's `StarsChanged`, `RankRecorded` and
  `CharacteristicPointsAllocated` in order. `RankRecorded` rows are written by the `progression.rank-publish`
  job from unpublished ranking entries. Consumed by home-view (stars and rank) and operations
  (allocations) ([ADR 0030](docs/adr/0030-progression-context.md)).
- `staff.workforce.events.v1` (key `playerId`): one player's `WorkforceChanged` and (round 12)
  `TrainingPointsChanged` in order. Staff-service sends `wallet.DebitRequested` (reasons `staff.hiring`,
  `staff.payroll`, `staff.training` (round 12)) and `wallet.CreditRequested` (`staff.refund`, also for
  trainings) in CASH through its own outbox; the hiring and training ids are random, the payroll id a UUID v5
  of `staff.payroll:<playerId>:<gameDay>`, the refund id a UUID v5 of `staff.refund:<requestId>`. Consumed by
  operations (the payroll and training points replicas) ([ADR 0035](docs/adr/0035-staff-context.md),
  [ADR 0041](docs/adr/0041-staff-training-and-managers.md)).
- `cargo.services.events.v1` (key `playerId`): one player's `CargoServicesChanged` in order (round 13). Cargo-service
  sends `wallet.CreditRequested` (`cargo.revenue`) and `wallet.DebitRequested` (`cargo.loss`) in CASH through its own
  outbox; the request id is a UUID v5 of `cargo:<playerId>:<gameDay>`. Consumed by operations (the passenger demand
  penalty) ([ADR 0044](docs/adr/0044-cargo-context.md)).
- Dead letters: `<topic>.<consumer-group>.dlt`.
- Dev: 3 partitions, RF 1. Prod: ≥ 6 partitions, RF 3, `min.insync.replicas=2`.
- Topics are declared in code (`NewTopic` beans) for dev, and by IaC in prod
  (`auto.create.topics.enable=false` in prod).

### Event catalogue

Every integration event, its topic and the payload record that defines its JSON. Add a row for
each new event or version.

| Event type | Version | Topic | Key | Payload record | Payload fields |
|---|---|---|---|---|---|
| `identity.UserRegistered` | 1 | `identity.user.events.v1` | `userId` | `auth-service` `adapter.out.messaging.UserRegisteredPayloadV1` | `userId` (UUID string), `username`, `email` |
| `player.PlayerCreated` | 1 | `player.player.events.v1` | `playerId` | `player-service` `adapter.out.messaging.PlayerCreatedPayloadV1` | `playerId`, `displayName`, `avatarUrl` (null), `rank` |
| `player.PlayerProfileUpdated` | 1 | `player.player.events.v1` | `playerId` | `player-service` `adapter.out.messaging.PlayerProfileUpdatedPayloadV1` | `playerId`, `displayName`, `avatarUrl` (null = removed); full new profile, not sent when nothing changed |
| `wallet.WalletOpened` | 1 | `wallet.wallet.events.v1` | `playerId` | `wallet-service` `adapter.out.messaging.WalletOpenedPayloadV1` | `playerId`, `balances` (currency name → whole units; every currency present) |
| `world.GameWorldStarted` | 1 | `world.world.events.v1` | `worldId` (`main`) | `world-service` `adapter.out.messaging.GameWorldStartedPayloadV1` | `worldId`, `gameEpoch`, `startedAt` (ISO-8601 UTC), `speed` (game s per real s); game time = `gameEpoch + (now - startedAt) × speed` |
| `wallet.WalletCredited` | 1 | `wallet.wallet.events.v1` | `playerId` | `wallet-service` `adapter.out.messaging.WalletCreditedPayloadV1` | `playerId`, `requestId`, `currency`, `amount`, `reason`, `balances` (every currency, after the credit) |
| `wallet.WalletDebited` | 1 | `wallet.wallet.events.v1` | `playerId` | `wallet-service` `adapter.out.messaging.WalletDebitedPayloadV1` | `playerId`, `requestId`, `currency`, `amount`, `reason`, `balances` (every currency, after the debit) |
| `wallet.WalletDebitRejected` | 1 | `wallet.wallet.events.v1` | `playerId` | `wallet-service` `adapter.out.messaging.WalletDebitRejectedPayloadV1` | `playerId`, `requestId`, `currency`, `amount`, `reason`, `balances` (unchanged), `rejectionCode` (`wallet.insufficient_funds`) |
| `wallet.DebitRequested` (command) | 1 | `wallet.wallet.commands.v1` | `playerId` | `wallet-service` `adapter.in.messaging.MoneyRequestV1` | `requestId` (UUID), `playerId`, `currency`, `amount` (> 0), `reason` (lowercase dotted code, e.g. `route.open`) |
| `wallet.CreditRequested` (command) | 1 | `wallet.wallet.commands.v1` | `playerId` | `wallet-service` `adapter.in.messaging.MoneyRequestV1` | same as `wallet.DebitRequested` |
| `network.RouteOpeningRequested` | 1 | `network.route.events.v1` | `playerId` | `network-service` `adapter.out.messaging.RouteOpeningRequestedPayloadV1` | `routeId`, `playerId`, `from`, `to` (IATA), `cost` (whole CASH units, after the discount), `requestId` (of the `wallet.DebitRequested` sent with it); added in ADR 0015 (additive, still v1): `hubId`, `grossCost`, `discountPercent` |
| `network.RouteOpened` | 1 | `network.route.events.v1` | `playerId` | `network-service` `adapter.out.messaging.RouteOpenedPayloadV1` | `routeId`, `playerId`, `from`, `to`, `fromLat`, `fromLon`, `toLat`, `toLon` (decimal degrees), `distanceKm` (great-circle, whole km); added in ADR 0015 (additive, still v1): `hubId` (null for routes opened before hubs); added in [ADR 0023](docs/adr/0023-operations-upstream-and-home.md) (additive, still v1): `fromMarketSize`, `toMarketSize` (World's market sizes 1..10 when the route was requested; left out when unknown, e.g. routes requested before round 7; consumers read a missing size as 5) |
| `network.RouteOpeningCancelled` | 1 | `network.route.events.v1` | `playerId` | `network-service` `adapter.out.messaging.RouteOpeningCancelledPayloadV1` | `routeId`, `playerId`, `reason` (`wallet.insufficient_funds`, `network.payment_timeout`) |
| `network.RouteClosed` | 1 | `network.route.events.v1` | `playerId` | `network-service` `adapter.out.messaging.RouteClosedPayloadV1` | `routeId`, `playerId` |
| `network.HubOpened` | 1 | `network.hub.events.v1` | `playerId` | `network-service` `adapter.out.messaging.HubOpenedPayloadV1` | `hubId`, `playerId`, `iata`, `latitude`, `longitude` (decimal degrees), `runwayCategory` (1–10), `free` (the first hub), `price` (whole CASH units, 0 when free) |
| `network.HubPurchaseCancelled` | 1 | `network.hub.events.v1` | `playerId` | `network-service` `adapter.out.messaging.HubPurchaseCancelledPayloadV1` | `hubId`, `playerId`, `iata`, `reason` (`wallet.insufficient_funds`, `network.payment_timeout`) |
| `fleet.AircraftOrdered` | 1 | `fleet.aircraft.events.v1` | `playerId` | `fleet-service` `adapter.out.messaging.AircraftOrderedPayloadV1` | `aircraftId`, `playerId`, `modelId`, `price` (whole CASH units), `requestId` (of the `wallet.DebitRequested` sent with it) |
| `fleet.AircraftDeliveryScheduled` | 1 | `fleet.aircraft.events.v1` | `playerId` | `fleet-service` `adapter.out.messaging.AircraftDeliveryScheduledPayloadV1` | `aircraftId`, `playerId`, `modelId`, `registration`, `deliveryDueAt` (ISO-8601 UTC, real time); the purchase was paid and the aircraft is `IN_DELIVERY` ([ADR 0020](docs/adr/0020-delivery-delay-and-selling-aircraft.md)) |
| `fleet.AircraftDelivered` | 1 | `fleet.aircraft.events.v1` | `playerId` | `fleet-service` `adapter.out.messaging.AircraftDeliveredPayloadV1` | `aircraftId`, `playerId`, `modelId`, `modelName`, `registration`, `economy`, `business`, `first` (seats); since round 6 published by the delivery job when the delivery is due, payload unchanged ([ADR 0020](docs/adr/0020-delivery-delay-and-selling-aircraft.md)) |
| `fleet.AircraftOrderCancelled` | 1 | `fleet.aircraft.events.v1` | `playerId` | `fleet-service` `adapter.out.messaging.AircraftOrderCancelledPayloadV1` | `aircraftId`, `playerId`, `reason` (`wallet.insufficient_funds`, `fleet.payment_timeout`) |
| `fleet.AircraftAssigned` | 1 | `fleet.aircraft.events.v1` | `playerId` | `fleet-service` `adapter.out.messaging.AircraftAssignedPayloadV1` | `aircraftId`, `playerId`, `routeId`, `weeklyRotations` (the number of departures); added in ADR 0021 (additive, still v1): `departures` (sorted minutes of the week, `0..10079`, Monday 00:00 = 0); a schedule change, also on the same route, is `AircraftUnassigned` (`player`) then `AircraftAssigned`; added in [ADR 0023](docs/adr/0023-operations-upstream-and-home.md) (additive, still v1): `economy`, `business`, `first` (seats), `cruiseKmh`, `roundTripMinutes` (one rotation, game minutes, ground time included), `distanceKm` (the route's); added in [ADR 0045](docs/adr/0045-cargo-upstream-and-staff-perks.md) (additive, still v1): `cargoTonnes` (above 0 for a freighter, whose seats are all 0; 0 for a passenger aircraft) |
| `fleet.AircraftUnassigned` | 1 | `fleet.aircraft.events.v1` | `playerId` | `fleet-service` `adapter.out.messaging.AircraftUnassignedPayloadV1` | `aircraftId`, `playerId`, `routeId`, `reason` (`player`, `route_closed`, `worn_out`); a reassignment is `AircraftUnassigned` (`player`) then `AircraftAssigned` |
| `fleet.MaintenanceCheckCompleted` | 1 | `fleet.aircraft.events.v1` | `playerId` | `fleet-service` `adapter.out.messaging.MaintenanceCheckCompletedPayloadV1` | `aircraftId`, `playerId`, `check` (`A`, `D`) |
| `fleet.AircraftSold` | 1 | `fleet.aircraft.events.v1` | `playerId` | `fleet-service` `adapter.out.messaging.AircraftSoldPayloadV1` | `aircraftId`, `playerId`, `modelId`, `registration`, `value` (whole CASH units), `requestId` (of the `wallet.CreditRequested`, reason `aircraft.sale`, sent with it) ([ADR 0020](docs/adr/0020-delivery-delay-and-selling-aircraft.md)) |
| `operations.FaresChanged` | 1 | `operations.market.events.v1` | `playerId` | `operations-service` `adapter.out.messaging.FaresChangedPayloadV1` | `routeId`, `playerId`, `economy`, `business`, `first` (whole CASH per seat and leg), `effectiveFromGameDay` (ISO date of the game calendar, the day after the change) ([ADR 0017](docs/adr/0017-operations-context.md)) |
| `operations.DailyResultSettled` | 1 | `operations.result.events.v1` | `playerId` | `operations-service` `adapter.out.messaging.DailyResultSettledPayloadV1` | `playerId`, `gameDay` (ISO date), `revenue`, `costs`, `profit` (whole CASH; `profit = revenue − costs`, before any carried loss), `passengers` (both legs), `routes` (route lines of the day); the wallet has credited or debited the day's net amount, or it was zero; round 9 (additive): `loanCharges`, `structuralProfit` (`profit − loanCharges`); round 10 (additive, [ADR 0036](docs/adr/0036-payroll-and-loan-extension.md)): `payroll`, and `structuralProfit` = `profit − loanCharges − payroll` |
| `operations.DailyResultUnpaid` | 1 | `operations.result.events.v1` | `playerId` | `operations-service` `adapter.out.messaging.DailyResultUnpaidPayloadV1` | `playerId`, `gameDay`, `amount` (the refused loss, carried into the next settled day), `reason` (`wallet.insufficient_funds`); round 9 (additive): `profit`, `revenue`, `costs`, `loanCharges`, `structuralProfit` of the day; round 10 (additive): `payroll` |
| `banking.LoanDisbursed` | 1 | `banking.loan.events.v1` | `playerId` | `banking-service` `adapter.out.messaging.LoanPayloads.LoanDisbursedPayloadV1` | `loanId`, `playerId`, `bankId`, `principal`, `annualRateBp`, `charges`, `total`, `weeklyPayment` (whole CASH), `termWeeks`; the wallet has credited the principal ([ADR 0027](docs/adr/0027-banking-context.md)) |
| `banking.LoanInstallmentPaid` | 1 | `banking.loan.events.v1` | `playerId` | `banking-service` `adapter.out.messaging.LoanPayloads.LoanInstallmentPaidPayloadV1` | `loanId`, `playerId`, `installment` (attempt number, from 1), `amount`, `remaining` (after it) |
| `banking.LoanInstallmentMissed` | 1 | `banking.loan.events.v1` | `playerId` | `banking-service` `adapter.out.messaging.LoanPayloads.LoanInstallmentMissedPayloadV1` | `loanId`, `playerId`, `installment`, `amount` (refused), `penalty` (5 %, added to the remainder), `consecutiveMisses` |
| `banking.LoanRepaid` | 1 | `banking.loan.events.v1` | `playerId` | `banking-service` `adapter.out.messaging.LoanPayloads.LoanRepaidPayloadV1` | `loanId`, `playerId`; nothing remains (last installment or full repayment) |
| `banking.LoanDefaulted` | 1 | `banking.loan.events.v1` | `playerId` | `banking-service` `adapter.out.messaging.LoanPayloads.LoanDefaultedPayloadV1` | `loanId`, `playerId`, `remaining`; three consecutive misses; no new loans until it is repaid |
| `banking.LoanTermsChanged` | 1 | `banking.loan.events.v1` | `playerId` | `banking-service` `adapter.out.messaging.LoanPayloads.LoanTermsChangedPayloadV1` | `loanId`, `playerId`, `weeklyPayment` (new), `weeksLeft`, `remaining`, `reason` (`REPAYMENT` \| `SHORTEN` \| `PENALTY` \| `EXTEND` since round 10), `changedAt` (ISO instant); a disbursed loan's weekly payment changed (round 9, [ADR 0031](docs/adr/0031-operations-banking-home-progression-upstream.md)); an extension records it every time ([ADR 0036](docs/adr/0036-payroll-and-loan-extension.md)) |
| `research.ResearchStarted` | 1 | `research.research.events.v1` | `playerId` | `research-service` `adapter.out.messaging.ResearchStartedPayloadV1` | `playerId`, `researchId`, `startedAt`, `completesAt` (ISO-8601 UTC, real time); informational, nobody consumes it yet |
| `research.ResearchCompleted` | 1 | `research.research.events.v1` | `playerId` | `research-service` `adapter.out.messaging.ResearchCompletedPayloadV1` | `playerId`, `researchId`, `track` (`GENERAL` \| `AIRCRAFT` \| `SERVICES` \| `CARGO`), `level`, `completedAt`, `effects` (list of `{kind, ref, value}`; `kind` one of `BANK_UNLOCK` (ref = bank id), `AIRCRAFT_UNLOCK` (ref = model id), `AUDIT_DISCOUNT_PERCENT` / `SIMULATION_DISCOUNT_PERCENT` (value = the player's new total), `LAB_LEVEL`, `CARGO_UNLOCKED`, `CHARACTERISTIC_POINTS`, `SERVICE_UNLOCK` (ref = `<SERVICE_ID>:PREMIUM\|BUDGET`, round 11), `PURCHASE_DISCOUNT_CAP_BP` (value = the player's new total cap in basis points, round 11), `CARGO_SERVICE_UNLOCK` (ref = `<CARGO_SERVICE_ID>:PREMIUM\|BUDGET`, two per item, round 13), `HIRING_DISCOUNT_PERCENT` / `TRAINING_DISCOUNT_PERCENT` / `MANAGER_COVER_BONUS` (value = the player's new total, round 13); `ref` / `value` null when unused). Consumers ignore unknown kinds and must accept unknown `track` values; totals: the larger wins, an older `completedAt` is ignored. Round 11's track and kinds are additive: still v1 ([ADR 0038](docs/adr/0038-services.md)), and so are round 13's ([ADR 0045](docs/adr/0045-cargo-upstream-and-staff-perks.md)) |
| `progression.StarsChanged` | 1 | `progression.standing.events.v1` | `playerId` | `progression-service` `adapter.out.messaging.ProgressionPayloads.StarsChangedPayloadV1` | `playerId`, `gameDay` (newest recorded day), `stars` (0..10), `previousStars` (`null` on the first day), `tier`, `sevenDayAverage`; on the first recorded day and every level change ([ADR 0030](docs/adr/0030-progression-context.md)) |
| `progression.RankRecorded` | 1 | `progression.standing.events.v1` | `playerId` | `progression-service` `adapter.out.messaging.ProgressionPayloads.RankRecordedPayloadV1` | `playerId`, `gameDay` (snapshot day), `position` (≥ 1, dense), `previousPosition` (`null` when unranked the day before), `players`, `sevenDayAverage`, `stars`, `tier` |
| `progression.CharacteristicPointsAllocated` | 1 | `progression.standing.events.v1` | `playerId` | `progression-service` `adapter.out.messaging.ProgressionPayloads.CharacteristicPointsAllocatedPayloadV1` | `playerId`, `characteristic`, `points` (this allocation), `total` (allocated to it now), `unallocated`, `allocatedAt` (ISO instant) |
| `staff.WorkforceChanged` | 1 | `staff.workforce.events.v1` | `playerId` | `staff-service` `adapter.out.messaging.StaffPayloads.WorkforceChangedPayloadV1` | `playerId`, `jobs`, `agencyWorkers`, `permanentWorkers`, `idleWorkers`, `dailyPayroll` (whole CASH per game day), `changedAt` (ISO instant); jobs, permanent staff or the pay changed (round 10, [ADR 0035](docs/adr/0035-staff-context.md)); round 12: also when only the payroll changed (a training), `dailyPayroll` is still the whole daily payroll, now with levels and managers; round 13: also when a manager cover perk changed the payroll |
| `staff.TrainingPointsChanged` | 1 | `staff.workforce.events.v1` | `playerId` | `staff-service` `adapter.out.messaging.StaffPayloads.TrainingPointsChangedPayloadV1` | `playerId`, `points` (object with all six characteristics `VALUE_FOR_MONEY`, `COMFORT`, `RELIABILITY`, `ONBOARD_EXPERIENCE`, `EXTRAS`, `SAFETY`, integers 0..150), `changedAt` (ISO instant); only when a training paid or a retirement changed `T[c]` (round 12, [ADR 0041](docs/adr/0041-staff-training-and-managers.md)) |
| `cargo.CargoServicesChanged` | 1 | `cargo.services.events.v1` | `playerId` | `cargo-service` `adapter.out.messaging.CargoServicesChangedPayloadV1` | `playerId`, `passengerDemandPenaltyBp` (integer 0..400, basis points, from the game day after `changedAt`), `changedAt` (ISO instant); only when a change moves the next game day's penalty (round 13, [ADR 0044](docs/adr/0044-cargo-context.md)) |

A repeated `requestId` is not applied again; its stored answer is published again with a new
`eventId` and the original payload and `occurredAt`. Consumers that add up amounts must
de-duplicate wallet answers by `requestId` ([ADR 0006](docs/adr/0006-wallet-credit-debit.md)).

`identity.UserRegistered` is also backfilled once by auth-service migration `V3` for user
accounts created before the outbox existed (`occurredAt` = account creation time).

### Event versioning
- Additive changes (new optional field) keep the version. Consumers must ignore unknown fields.
- Breaking changes: new `eventVersion` and, if consumers cannot handle both, a new `.v2` topic
  with a dual-publish period. Record every breaking change in an ADR.
- `structuralProfit` of the operations result events is one opaque amount, "the day's structural profit"; its components grow additively within v1: round 9 `revenue − costs − loanCharges`, round 10 `− payroll` ([ADR 0036](docs/adr/0036-payroll-and-loan-extension.md)).

### Consumers (idempotent / inbox)
- Each consuming service has `processed_event(consumer VARCHAR, event_id UUID, processed_at,
  PRIMARY KEY(consumer, event_id))`.
- Mapped by the JPA entity `ProcessedEventEntity` (composite key). Every service creates the table
  in its migrations, even before it consumes anything, because Hibernate validates all mapped
  entities at startup.
- Listener → input port, in one transaction: `processedEventStore.markProcessed(consumer, eventId)`
  (a native `INSERT … ON CONFLICT DO NOTHING` through the `EntityManager`; returns `false` if
  already handled → return), then apply the change (and possibly write its own outbox rows).
  Native because `find` + `persist` races on concurrent duplicate delivery: the loser's
  constraint violation marks its whole transaction rollback-only.
- Manual ack after commit (`AckMode.RECORD`, `enable.auto.commit=false`).
- `DefaultErrorHandler` with exponential backoff (e.g. 1 s → 30 s, 5 attempts), then
  `DeadLetterPublishingRecoverer`. Deserialization and validation errors are non-retryable.
- Consumers must tolerate duplicates and out-of-order delivery across aggregates.
- The inbox is reached through an application output port (e.g. `ProcessedEvents.markProcessed(eventId)`
  in player-service, implemented in `adapter.out.messaging` with `ProcessedEventStore`), so the
  use case does the duplicate check inside its own `@Transactional` method. The listener in
  `adapter.in.messaging` only parses the envelope into its own payload record (never another
  service's classes), ignores event types it does not handle, and throws a non-retryable
  exception for unknown versions or bad shapes.

| Consumer group | Topic | Handles | Dead-letter topic |
|---|---|---|---|
| `player-service` | `identity.user.events.v1` | `identity.UserRegistered` v1 → create `Player` | `identity.user.events.v1.player-service.dlt` |
| `wallet-service` | `player.player.events.v1` | `player.PlayerCreated` v1 → open `Wallet` with starting balances (other player events ignored) | `player.player.events.v1.wallet-service.dlt` |
| `wallet-service` | `wallet.wallet.commands.v1` | `wallet.DebitRequested` v1 / `wallet.CreditRequested` v1 → debit / credit under `PESSIMISTIC_WRITE`, idempotent by `eventId` (inbox) and `requestId` (`wallet_request`); unknown commands go to the DLT | `wallet.wallet.commands.v1.wallet-service.dlt` |
| `network-service` | `wallet.wallet.events.v1` | `wallet.WalletDebited` v1 → route or hub `ACTIVE`, audit `COMPLETED` (or, if already cancelled by the payment timeout, a `wallet.CreditRequested` refund); `wallet.WalletDebitRejected` v1 → route, hub or audit `CANCELLED`. Found by `requestId` under `PESSIMISTIC_WRITE`; other event types and unknown request ids ignored | `wallet.wallet.events.v1.network-service.dlt` |
| `fleet-service` | `wallet.wallet.events.v1` | `wallet.WalletDebited` v1 → purchase: aircraft `IN_DELIVERY` + `fleet.AircraftDeliveryScheduled` (the delivery job delivers it later, [ADR 0020](docs/adr/0020-delivery-delay-and-selling-aircraft.md)) / check completed (or, after the payment timeout, a `wallet.CreditRequested` refund); `wallet.WalletDebitRejected` v1 → order cancelled / check dropped. Found by `requestId` under `PESSIMISTIC_WRITE`; other event types (also `WalletCredited` for refunds and sales) and unknown request ids ignored | `wallet.wallet.events.v1.fleet-service.dlt` |
| `fleet-service` | `network.route.events.v1` | `network.RouteOpened` v1 → route replica row; `network.RouteClosed` v1 → replica closed (tombstone if unseen), then every aircraft on it unassigned (`route_closed`), one per transaction; other route events ignored | `network.route.events.v1.fleet-service.dlt` |
| `fleet-service` | `world.world.events.v1` | `world.GameWorldStarted` v1 → `game_clock` (wear and age run on game time) | `world.world.events.v1.fleet-service.dlt` |
| `fleet-service` | `research.research.events.v1` | `research.ResearchCompleted` v1 → `AIRCRAFT_UNLOCK` effects into `player_unlocked_model` (inbox, `INSERT … ON CONFLICT DO NOTHING`); `PURCHASE_DISCOUNT_CAP_BP` (the event's largest valid `value`, 1..10,000 bp) into `purchase_discount_cap` (same inbox row; `INSERT … ON CONFLICT DO NOTHING` with the base 600, then `PESSIMISTIC_WRITE`, raised only when larger; round 11, [ADR 0039](docs/adr/0039-multiple-aircraft-orders.md)); unknown kinds, `track` values, `null` entries, unknown or open models ignored; neither effect → nothing written; `ResearchStarted` ignored ([ADR 0028](docs/adr/0028-research-upstream-unlocks-and-discounts.md)) | `research.research.events.v1.fleet-service.dlt` |
| `operations-service` | `network.route.events.v1` | `network.RouteOpened` v1 → `RouteMarket` at the reference fares (missing `fromMarketSize` / `toMarketSize` = 5) and the player's settlement cursor on the first route; `network.RouteClosed` v1 → market closed (tombstone if unseen; a later `RouteOpened` of it is ignored); other route events ignored ([ADR 0017](docs/adr/0017-operations-context.md)) | `network.route.events.v1.operations-service.dlt` |
| `operations-service` | `fleet.aircraft.events.v1` | `fleet.AircraftAssigned` v1 → closes the aircraft's open segment and opens a new one (seats, `cabinUnits` = economy + 2 × business + 3 × first, `cruiseKmh`, `distanceKm`, `departures`); without the round 7 fields or `departures` no segment is opened (WARN); an assignment with `cargoTonnes` above 0 (a freighter) is ignored (round 13, [ADR 0045](docs/adr/0045-cargo-upstream-and-staff-perks.md)); `fleet.AircraftUnassigned` v1 → open segment closed; other aircraft events ignored | `fleet.aircraft.events.v1.operations-service.dlt` |
| `operations-service` | `world.world.events.v1` | `world.GameWorldStarted` v1 → `game_clock` (segments, cooldowns and game days run on game time) | `world.world.events.v1.operations-service.dlt` |
| `operations-service` | `wallet.wallet.events.v1` | `wallet.WalletCredited` / `wallet.WalletDebited` v1 → day `SETTLED` + `DailyResultSettled`, or study `COMPLETED` (after the payment timeout: a `study.refund` credit); `wallet.WalletDebitRejected` v1 → day `UNPAID` + `DailyResultUnpaid` and the loss carried on the cursor, or study `CANCELLED`. Found by `requestId` (and player) under `PESSIMISTIC_WRITE`; other event types, other askers' request ids and a credit answer to a debit (or the reverse) ignored | `wallet.wallet.events.v1.operations-service.dlt` |
| `operations-service` | `research.research.events.v1` | `research.ResearchCompleted` v1 → `AUDIT_DISCOUNT_PERCENT` / `SIMULATION_DISCOUNT_PERCENT` totals into `player_study_discount` (inbox; row inserted `ON CONFLICT DO NOTHING`, then `PESSIMISTIC_WRITE`; per kind the larger total wins and an older `completedAt` is ignored; missing `completedAt` = envelope `occurredAt`); `SERVICE_UNLOCK` effects into `service_unlock` (own transaction, inbox key name-based on `service-unlock:<eventId>`, `INSERT … ON CONFLICT DO NOTHING`; unknown services or sides ignored, round 11, [ADR 0038](docs/adr/0038-services.md)); other kinds ignored; no discount effect → nothing written ([ADR 0028](docs/adr/0028-research-upstream-unlocks-and-discounts.md)) | `research.research.events.v1.operations-service.dlt` |
| `operations-service` | `banking.loan.events.v1` | `banking.LoanDisbursed` v1 → `loan_charge` `ACTIVE` with its `weeklyPayment`; `banking.LoanTermsChanged` v1 → new `weeklyPayment` when `changedAt` is newer; `banking.LoanRepaid` v1 → `CLOSED`; `banking.LoanDefaulted` v1 → `DEFAULTED` (still charged). Inbox by `eventId`, row inserted `ON CONFLICT DO NOTHING`, then `PESSIMISTIC_WRITE`; installment events and others ignored ([ADR 0031](docs/adr/0031-operations-banking-home-progression-upstream.md)) | `banking.loan.events.v1.operations-service.dlt` |
| `operations-service` | `progression.standing.events.v1` | `progression.CharacteristicPointsAllocated` v1 → `characteristic_allocation` (the larger total wins; missing `allocatedAt` = `occurredAt`); `SAFETY`, unknown characteristics, `StarsChanged`, `RankRecorded` ignored ([ADR 0031](docs/adr/0031-operations-banking-home-progression-upstream.md)) | `progression.standing.events.v1.operations-service.dlt` |
| `operations-service` | `staff.workforce.events.v1` | `staff.WorkforceChanged` v1 → `payroll_rate` (`dailyPayroll`; the newer `changedAt` wins, missing or malformed = `occurredAt`); row inserted `ON CONFLICT DO NOTHING`, then `PESSIMISTIC_WRITE`; the settlement stores it on the day's result ([ADR 0036](docs/adr/0036-payroll-and-loan-extension.md)). Round 12: `staff.TrainingPointsChanged` v1 → `training_points_history` row of `effective_from_game_day` = the game day of `changedAt` (`game_clock` replica) + 1 (all six points required, else DLT; missing or malformed `changedAt` = `occurredAt`); inserted `ON CONFLICT DO NOTHING`, else that row `PESSIMISTIC_WRITE` and replaced only by a newer `changedAt`; the characteristics of day D use the newest row on or before D ([ADR 0041](docs/adr/0041-staff-training-and-managers.md)) | `staff.workforce.events.v1.operations-service.dlt` |
| `operations-service` | `cargo.services.events.v1` | `cargo.CargoServicesChanged` v1 → `cargo_demand_penalty_history` row of `effective_from_game_day` = the game day of `changedAt` (`game_clock` replica) + 1 (`passengerDemandPenaltyBp` required, 0..400, else DLT; missing or malformed `changedAt` = `occurredAt`); inserted `ON CONFLICT DO NOTHING`, else that row `PESSIMISTIC_WRITE` and replaced only by a newer `changedAt`; the demand of day D uses the newest row on or before D ([ADR 0045](docs/adr/0045-cargo-upstream-and-staff-perks.md)) | `cargo.services.events.v1.operations-service.dlt` |
| `banking-service` | `research.research.events.v1` | `research.ResearchCompleted` v1 → `BANK_UNLOCK` effects into `unlocked_bank` (`ref` = bank id, else the bank whose unlock research is `researchId`; `INSERT … ON CONFLICT DO NOTHING`); unknown kinds, unknown banks, missing or null `effects` ignored; other research events ignored ([ADR 0027](docs/adr/0027-banking-context.md)) | `research.research.events.v1.banking-service.dlt` |
| `banking-service` | `world.world.events.v1` | `world.GameWorldStarted` v1 → `game_clock` (installments and daily rates run on game time) | `world.world.events.v1.banking-service.dlt` |
| `banking-service` | `wallet.wallet.events.v1` | `wallet.WalletCredited` v1 → loan `ACTIVE` + `LoanDisbursed`; `wallet.WalletDebited` v1 → installment or repayment paid (after the payment timeout: a `loan.refund` credit); `wallet.WalletDebitRejected` v1 → installment missed (penalty, maybe `LoanDefaulted`) or repayment rejected. Found by `requestId` and player under the player lock and `PESSIMISTIC_WRITE`; other event types and other askers' request ids ignored | `wallet.wallet.events.v1.banking-service.dlt` |
| `banking-service` | `operations.result.events.v1` | `operations.DailyResultSettled` / `DailyResultUnpaid` v1 (round 12, [ADR 0042](docs/adr/0042-market-loans-rating-and-forecast.md)) → two mini transactions: inbox + `structural_profit_day` insert-if-absent (`playerId`, `gameDay`, `structuralProfit`; absent `structuralProfit` records nothing), then, on every delivery, the judging of the player's unjudged market-loan forecast due by `gameDay` (`credit_rating` row, then the forecast row; judged once, `judged_at IS NULL` backstop); other operations events ignored | `operations.result.events.v1.banking-service.dlt` |
| `research-service` | `player.player.events.v1` | `player.PlayerCreated` v1 → research profile and budget cursor (advisory lock `research.cursor:<playerId>`, inserts if absent); other player events ignored ([ADR 0026](docs/adr/0026-research-context.md)) | `player.player.events.v1.research-service.dlt` |
| `research-service` | `world.world.events.v1` | `world.GameWorldStarted` v1 → `game_clock` (budget days and Lab rates run on game days) | `world.world.events.v1.research-service.dlt` |
| `research-service` | `wallet.wallet.events.v1` | `wallet.WalletDebited` / `wallet.WalletDebitRejected` v1 → research purchase `IN_PROGRESS` + `ResearchStarted` or back to `AVAILABLE`, Lab debit → CASH credit or `CANCELLED` (after the payment timeout: a `research.refund` credit); `wallet.WalletCredited` v1 → Lab `COMPLETED`. Found by `requestId` under `PESSIMISTIC_WRITE`; budget and refund answers and other askers' request ids ignored | `wallet.wallet.events.v1.research-service.dlt` |
| `progression-service` | `operations.result.events.v1` | `operations.DailyResultSettled` / `DailyResultUnpaid` v1 → `Standing.recordDay` (`structuralProfit`, else `profit`, else −`amount` for an unpaid day; the newer event of a day wins only if it carries `structuralProfit`; days older than the 14-day window ignored) and `StarsChanged` on the first day and every level change; `FaresChanged` ignored ([ADR 0030](docs/adr/0030-progression-context.md)) | `operations.result.events.v1.progression-service.dlt` |
| `progression-service` | `world.world.events.v1` | `world.GameWorldStarted` v1 → `game_clock` (the ranking day) | `world.world.events.v1.progression-service.dlt` |
| `progression-service` | `player.player.events.v1` | `player.PlayerCreated` / `PlayerProfileUpdated` v1 → `player_name` (conditional upsert, a newer event wins); only `displayName` is read | `player.player.events.v1.progression-service.dlt` |
| `progression-service` | `research.research.events.v1` | `research.ResearchCompleted` v1 → the `value`s of its `CHARACTERISTIC_POINTS` effects into the unallocated pool, once per research (`characteristic_grant` PK `(player_id, research_id)`); other kinds and research events ignored | `research.research.events.v1.progression-service.dlt` |
| `staff-service` | `network.hub.events.v1` | `network.HubOpened` v1 → 25 jobs (`staffed_asset` insert-if-absent, workforce created with its payroll cursor on the first asset); other hub events ignored ([ADR 0035](docs/adr/0035-staff-context.md)) | `network.hub.events.v1.staff-service.dlt` |
| `staff-service` | `network.route.events.v1` | `network.RouteOpened` v1 → `6 + floor(distanceKm / 1,500)` jobs (`distanceKm` required); `network.RouteClosed` v1 → its jobs removed (before its open: a tombstone, a late open ignored); other route events ignored | `network.route.events.v1.staff-service.dlt` |
| `staff-service` | `fleet.aircraft.events.v1` | `fleet.AircraftDelivered` v1 → `3 + ceil(cabinUnits / 30)` jobs (a missing seat class counts 0); `fleet.AircraftSold` v1 → its jobs removed; other aircraft events ignored | `fleet.aircraft.events.v1.staff-service.dlt` |
| `staff-service` | `research.research.events.v1` | `research.ResearchCompleted` v1 (round 13, [ADR 0045](docs/adr/0045-cargo-upstream-and-staff-perks.md)) → two mini transactions: inbox + `research_perk` (`HIRING_DISCOUNT_PERCENT`, `TRAINING_DISCOUNT_PERCENT`, `MANAGER_COVER_BONUS`; inserted `ON CONFLICT DO NOTHING`, else `PESSIMISTIC_WRITE`; the larger total of each kind wins), then, on every delivery, the workforce recomputed under its `PESSIMISTIC_WRITE` (`WorkforceChanged` only when the payroll changed); other kinds and research events ignored | `research.research.events.v1.staff-service.dlt` |
| `staff-service` | `world.world.events.v1` | `world.GameWorldStarted` v1 → `game_clock` (payroll days run on game days) | `world.world.events.v1.staff-service.dlt` |
| `staff-service` | `wallet.wallet.events.v1` | `wallet.WalletDebited` / `WalletDebitRejected` v1 → hiring `HIRED` (capped at the agency workers, excess refunded) or `REJECTED`, training `TRAINED` (round 12: capped at the workers still eligible, excess refunded) or `REJECTED`, payroll day `PAID` or `REJECTED` (carried into the next day); a debit after the hiring or training timeout → one `staff.refund` credit; `WalletCredited` and other askers' answers ignored. Owner found by a scalar read of `requestId`, then the workforce or cursor row `PESSIMISTIC_WRITE` | `wallet.wallet.events.v1.staff-service.dlt` |
| `cargo-service` | `network.route.events.v1` | `network.RouteOpened` v1 → cargo market at the reference rate (missing `fromMarketSize` / `toMarketSize` = 5), `INSERT … ON CONFLICT DO NOTHING`; `network.RouteClosed` v1 → market closed (before its open: a tombstone, a late open ignored); other route events ignored ([ADR 0044](docs/adr/0044-cargo-context.md)) | `network.route.events.v1.cargo-service.dlt` |
| `cargo-service` | `fleet.aircraft.events.v1` | `fleet.AircraftAssigned` v1 with `cargoTonnes` > 0 → closes the aircraft's open freighter segment and opens a new one (`cargoTonnes`, `departures` required, `roundTripMinutes`); 0 or absent = a passenger aircraft, ignored; `fleet.AircraftUnassigned` v1 → closes the open segment, if any | `fleet.aircraft.events.v1.cargo-service.dlt` |
| `cargo-service` | `world.world.events.v1` | `world.GameWorldStarted` v1 → `game_clock` (cargo days, rates and cooldowns run on game time) | `world.world.events.v1.cargo-service.dlt` |
| `cargo-service` | `research.research.events.v1` | `research.ResearchCompleted` v1 → `CARGO_UNLOCKED` (cargo opened, the settlement cursor created) and `CARGO_SERVICE_UNLOCK` (`<SERVICE_ID>:PREMIUM` or `:BUDGET`) into `cargo_unlock`; unknown kinds, services and sides ignored | `research.research.events.v1.cargo-service.dlt` |
| `cargo-service` | `wallet.wallet.events.v1` | `wallet.WalletCredited` / `WalletDebited` v1 → cargo day `SETTLED`; `wallet.WalletDebitRejected` v1 → `UNPAID`; answers to other askers' requests ignored | `wallet.wallet.events.v1.cargo-service.dlt` |
| `home-view-service` | `player.player.events.v1` | `player.PlayerCreated` v1, `player.PlayerProfileUpdated` v1 → player section of `home_dashboard` | `player.player.events.v1.home-view-service.dlt` |
| `home-view-service` | `wallet.wallet.events.v1` | `wallet.WalletOpened` v1, `wallet.WalletCredited` v1, `wallet.WalletDebited` v1 → wallet section of `home_dashboard` (balances replaced; `WalletDebitRejected` ignored) | `wallet.wallet.events.v1.home-view-service.dlt` |
| `home-view-service` | `world.world.events.v1` | `world.GameWorldStarted` v1 → `game_clock` (game time computed at read time) | `world.world.events.v1.home-view-service.dlt` |
| `home-view-service` | `network.route.events.v1` | `network.RouteOpened` v1 → upsert `home_route`; `network.RouteClosed` v1 → delete it and keep a tombstone (a later `RouteOpened` of a closed route is ignored); other route events ignored | `network.route.events.v1.home-view-service.dlt` |
| `home-view-service` | `network.hub.events.v1` | `network.HubOpened` v1 → upsert `home_hub` (inbox by `eventId`, advisory lock per hub, an older `occurredAt` is ignored); `network.HubPurchaseCancelled` and other hub events ignored ([ADR 0014](docs/adr/0014-airport-markets-and-home-hubs.md)) | `network.hub.events.v1.home-view-service.dlt` |
| `home-view-service` | `fleet.aircraft.events.v1` | `fleet.AircraftDeliveryScheduled` v1 → `home_fleet` on order +1; `fleet.AircraftDelivered` v1 → aircraft +1, unassigned +1, on order −1 (never below 0, silently); `fleet.AircraftAssigned` v1 → unassigned −1; `fleet.AircraftUnassigned` v1 → unassigned +1; `fleet.AircraftSold` v1 → aircraft −1, unassigned −1 ([ADR 0020](docs/adr/0020-delivery-delay-and-selling-aircraft.md)). Once per `eventId` (no stale-time guard: deltas of different aircraft may arrive out of `occurredAt` order, ADR 0012), clamped to `0 ≤ unassigned ≤ aircraft` (WARN); other aircraft events ignored | `fleet.aircraft.events.v1.home-view-service.dlt` |
| `home-view-service` | `operations.result.events.v1` | `operations.DailyResultSettled` v1 → upsert `home_operations` (revenue, costs, profit, `unpaid` false); `operations.DailyResultUnpaid` v1 → `profit` = −`amount`, revenue and costs null, `unpaid` true; round 9: an unpaid event with `profit`, `revenue`, `costs` shows those. Inbox by `eventId`, advisory lock per player (`home.operations`), latest game day wins for the block (an older day, or an earlier event of the same day, does not replace it); every day within the seven ending at the newest also goes into `home_result_day` (`lastSevenDays`: `profit` and `structuralProfit`); `operations.FaresChanged` and other events ignored ([ADR 0023](docs/adr/0023-operations-upstream-and-home.md), [ADR 0031](docs/adr/0031-operations-banking-home-progression-upstream.md)) | `operations.result.events.v1.home-view-service.dlt` |
| `home-view-service` | `progression.standing.events.v1` | `progression.StarsChanged` v1 → stars, tier, average and day of `home_standing`; `progression.RankRecorded` v1 → position, players and the last seven positions (`home_rank_position`). Inbox by `eventId`, advisory lock `home.standing:<playerId>`, a newer game day wins; `CharacteristicPointsAllocated` ignored ([ADR 0031](docs/adr/0031-operations-banking-home-progression-upstream.md)) | `progression.standing.events.v1.home-view-service.dlt` |

---

## 8. Security
- `auth-service` issues JWTs (`sub` = userId, `preferred_username`, `iat`, `exp`,
  `iss` = `airline-manager-auth`), signed **HS256** (pinned, not derived from the secret length).
  Services verify with Spring's OAuth2 resource server (`NimbusJwtDecoder`, HS256, issuer check).
  Move to asymmetric keys (RS256/EdDSA + JWKS endpoint) before production so other services
  can verify without the shared secret.
- `gateway-service` (WebFlux resource server, `NimbusReactiveJwtDecoder`, HS256, issuer check)
  validates the JWT on every `/api/**` route except `/api/auth/**` (other paths are denied). It
  drops any client-sent `X-Player-Id` and forwards `X-Player-Id` from `sub`, plus the original
  `Authorization` header. Downstream services also validate the token (defence in depth) and
  trust only the token, not client-supplied ids or headers.
- Secrets come from environment variables / a secret manager. Never commit `.env`.
- Passwords: BCrypt (cost ≥ 10) behind a `PasswordHasher` port.
- Login errors never reveal whether the username exists.

---

## 9. Persistence (JPA only)
- **All database access goes through JPA** (Hibernate via Spring Data JPA, or the
  `EntityManager` for infrastructure such as the outbox). Do **not** use `JdbcTemplate`,
  `NamedParameterJdbcTemplate`, jOOQ, MyBatis or raw JDBC. If a query cannot be written in JPQL
  or the Criteria API, use a native query through the `EntityManager` / `@Query(nativeQuery = true)`
  inside the persistence adapter, and comment why.
- PostgreSQL 16, **one schema per service** in the shared database (`auth-service`: `public`;
  `player-service`: `player`; `wallet-service`: `wallet`; `home-view-service`: `home_view`; `world-service`: `world`; `network-service`: `network`;
  `fleet-service`: `fleet`). Set `spring.flyway.schemas=<schema>`, `hibernate.default_schema`
  **and** `currentSchema=<schema>` on the JDBC URL: native queries (inbox, advisory locks) are not
  schema-qualified, so without it they would hit `public`. Migrations with Flyway at
  `services/<svc>/src/main/resources/db/migration`, `V<n>__<description>.sql`. Flyway owns the
  schema; Hibernate only validates it.
- Migrations are forward-only and backward-compatible with the previous app version
  (expand → migrate → contract) so rolling deploys work.
- `spring.jpa.hibernate.ddl-auto=validate`, `open-in-view=false`.
- JPA entities live in `adapter.out.persistence` and are mapped to/from domain objects.
  Domain classes are never annotated with `@Entity`. Naming: `<Aggregate>JpaEntity`,
  `<Aggregate>SpringDataRepository` (package-private), `<Aggregate>PersistenceAdapter`
  (implements the application's repository port and does the mapping).
- One Spring Data repository per aggregate root, never per child entity. Child entities and
  collections are mapped with cascade from the aggregate's JPA entity.
- **Pessimistic locking, no `@Version`** (section 5, [ADR 0001](docs/adr/0001-pessimistic-locking.md)).
  Adapters expose `findByIdForUpdate` (`@Lock(LockModeType.PESSIMISTIC_WRITE)`) for use cases that
  change an aggregate, and use `AdvisoryLocks` to serialise creation of unique values.
- Use `saveAndFlush` in adapters when the application needs constraint violations to surface
  inside the use case (e.g. unique username race), otherwise `save`.
- Map JSON columns with `@JdbcTypeCode(SqlTypes.JSON)`; map `TEXT` with `columnDefinition = "text"`.
- Fetching: associations are `LAZY` by default; load what a use case needs with `JOIN FETCH` or
  an entity graph in the adapter. `open-in-view` stays off, so lazy loading outside the
  transaction is a bug.
- Read models (e.g. `home_dashboard`) are also JPA entities, owned by the query service.
- Ids: UUIDv7 or database sequences generated in the adapter; expose as typed ids
  (`UserId`, `PlayerId`) in the domain.

---

## 10. Testing strategy

| Level | What | Tools | Where |
|---|---|---|---|
| Domain unit | Aggregates, value objects, invariants, events emitted | JUnit 5, AssertJ | `src/test/.../domain` (no Spring) |
| Application | Use cases with in-memory fakes for out-ports | JUnit 5 | `src/test/.../application` |
| Architecture | Layer rules, no framework in domain, no adapter-to-adapter calls | ArchUnit | `ArchitectureTest` per service |
| Adapter integration | JPA mappings, Flyway, outbox relay, Kafka listeners | `@DataJpaTest`, Testcontainers (Postgres, Kafka) | `src/test/.../adapter` |
| Web | Controllers, validation, ProblemDetail mapping | `@WebMvcTest` | `src/test/.../adapter/in/web` |
| Contract (hand-written, pre round 9) | Producer JSON and consumer parsing of one event | `OutboxDomainEventPublisherTest`, listener tests with copied producer JSON | `src/test/.../adapter` |
| Contract (Pact, round 9 on) | Consumer-driven contracts: every consumed event and every service-to-service HTTP call | pact-jvm 4.7.7, spec V4, `libs/contract-testing` | `src/test/.../contract/pact`, files in `contracts/pacts` |
| Contract (Pact, frontend, round 10 on) | Consumer `web`: every endpoint the browser calls, through the real api function and zod schema; verified by each service's `WebHttpPactProviderTest` | pact-js 17.1.4 (`PactV4`, spec V4), Vitest; pact-jvm on the provider side | `frontend/web/src/**/*.pact.test.ts`, files `contracts/pacts/web-<service>.json` |

`./gradlew build` runs unit, web-slice, ArchUnit and Pact **provider** tests. Tests tagged
`@Tag("integration")` (Testcontainers; need Docker) run with `./gradlew integrationTest`. Pact
**consumer** tests (tag `pact-consumer`) run with `./gradlew pactConsumerTests`; the frontend's with
`cd frontend/web && npm run test:pact` (excluded from `npm test`).

**End-to-end steps must be possible in the game's rules.** Check an aircraft step against fleet's `FitRule`
(range and runway category) and its cost against the player's cash and R$ before a brief freezes it: round 13's
brief put a 2,200 km freighter on a 5,492 km route, and the smoke had to fly another one.

### The Pact layer (ADR 0033)

- **Consumer side** (`<Provider>EventsPactTest`, `WorldHttpPactTest`, tag `pact-consumer`): the consumer
  states only the fields it reads. A message example (our envelope built by `EnvelopePact`, topic and key as
  metadata) is fed as a `ConsumerRecord` to the **real listener** with a recording fake input port, and the
  test asserts the fact or command the listener built. An HTTP example is served by the Pact mock server to
  the **real** `RestClient` adapter. `pactConsumerTests` deletes and regenerates `contracts/pacts/<consumer>-*.json`.
- **Provider side** (`<Self>MessagePactProviderTest`, `WorldHttpPactProviderTest`, tag `pact-provider`):
  each message interaction is produced from the **real domain event**, mapped by the service's real
  `OutboxDomainEventPublisher` and enveloped by `EventEnvelopes.toJson`, the code the outbox relay runs
  (`WireEnvelopes`). HTTP interactions run against the controllers in a `@WebMvcTest` (`MockMvcTestTarget`,
  `@State` stubs of the query ports, real security with a mocked `JwtDecoder`). A provider with message and
  HTTP interactions splits them with `@PactFilter`.
- **Vocabulary:** message descriptions are `"<eventType> v<n>"` or `"<eventType> v<n>: <variant>"`; a nullable
  field the consumer reads gets its own `": <field> null"` interaction; fixed examples only, so regeneration
  is byte-identical.
- **CI:** job `contracts` runs `pactConsumerTests` and `npm run test:pact` and fails when `contracts/pacts`
  changed; the provider verifications run in the `backend` job. No Pact Broker (ADR 0034: one repository,
  one commit; revisit when a service gets its own release pipeline).
- The gateway has no pact (it forwards bytes; `ProxyControllerTest`).

### Frontend pacts (ADR 0034)

- **Consumer `web`** (`src/features/<f>/api/<module>.pact.test.ts`, `// @vitest-environment node`, helpers in
  `src/shared/testing/pact/webPact.ts`): each test calls the **real api function** against the Pact mock server
  (base URL set with `setApiBaseUrlForTests`), so the request is the app's and the answer is parsed by the
  **real zod schema**. Per endpoint: the success shape (every field the schema requires), one interaction per
  error code the module maps (`"<METHOD> <path>: <code>"`, body `{ code }`, `application/problem+json`), one per
  nullable block a screen reads (`": <field> null"`). State `"player 11111111-2222-4333-8444-555555555555 is
  logged in[ and …]"`; `Authorization` by regex. `npm run test:pact` deletes `contracts/pacts/web-*.json` and
  regenerates them (byte-identical).
- **Provider** (`<service>/src/test/.../contract/pact/WebHttpPactProviderTest.java`, tag `pact-provider`,
  `@PactFilter("Synchronous/HTTP")`): all controllers in a `@WebMvcTest` with the real `SecurityConfig` and
  exception handler, `@MockBean` ports, a mocked `JwtDecoder` whose subject is the state's player, `@State`
  methods stubbing the ports for that player. Message providers filter `Asynchronous/Messages`.
- **One provider state per variant the consumer reads.** A brief freezes a provider state for every response
  variant a screen distinguishes (each status value, each nullable block, each error code). Round 11 froze two
  order states for five status values, so `PAID`, `REJECTED` and `TIMED_OUT` share "has an order being paid"
  through a status regex: the pact proves the shape, not that the provider can answer each status. Round 12 added
  the three missing states (P12): every order status has its own state and the interactions match exact values.
- **A state name shared by two features of one provider** (round 12: operations' "… has no game day yet" serves
  the characteristics and the forecast): Pact JVM runs every `@State` method of that name, so each method stubs
  only its own port and never resets another's. Prefer a new name; share one only when the brief freezes it.
- **Size after round 13:** 13 `web-*.json` files with 259 interactions and 52 message and service-to-service
  files. Cargo (round 13) has one state per result status, per cooldown and per lock ([ADR 0044](docs/adr/0044-cargo-context.md)).
- Hand-written contract tests are removed only case by case, when every variant is an interaction (ADR 0034
  lists them with verdicts). Schema tests stay for invalid input; client behaviour (URL encoding, broken
  bodies) stays in the fetch-mocked tests.

Rules: every aggregate method has a test for its happy path and each invariant. Every bug fix
starts with a failing test. Do not mock domain objects.

---

## 11. Observability & operations
- Actuator `health` (liveness/readiness groups) and `prometheus` endpoints.
- Structured JSON logs with `traceId`, `spanId`, `playerId` (never passwords, tokens, emails
  in logs at INFO).
- Micrometer tracing with OpenTelemetry; propagate trace context into Kafka headers.
- Metrics to watch: outbox oldest pending age (`outbox.pending.oldest.age.seconds`), outbox
  `outbox.failed` / `outbox.dead` counters (a `DEAD` row needs a human, ADR 0018), consumer lag
  per group, DLT message count.
- Every service has a Dockerfile (multi-stage, non-root runtime user) and a `docker-compose`
  entry. Config via Spring profiles `local` and `docker`; prod config via env.

---

## 12. How to add a new bounded context (checklist)

1. Write a short ADR: purpose, aggregates, events published/consumed, ubiquitous language.
2. `services/<ctx>-service/` with `build.gradle.kts` (depends on `libs:domain-core`,
   `libs:outbox`, `spring-boot-starter-data-jpa`), `Dockerfile` (copy `auth-service`'s: all images share
   one Gradle cache), Flyway `V1__…` including
   `outbox_event` and `processed_event` tables (required: the outbox library maps both with JPA).
3. Add to `settings.gradle.kts`, `docker-compose.yml`, gateway routes.
4. Create the package skeleton from section 4. Start with the domain model and its tests.
5. Add `ArchitectureTest` (copy from `auth-service`).
6. Define topic(s) and event payload records; document them in section 7 / the ADR.
7. Add consumers in `home-view-service` if the Home screen shows the new data.
8. Wire it everywhere, as `research-service` (8090) and `banking-service` (8091) were in round 8:
   the service and the gateway's `depends_on` in `docker-compose.yml`; the gateway's Java routes
   (`GatewayProperties`, `WebClientConfig`, `ProxyController`, `ProxyControllerTest`) and its three
   ymls; the CI image matrix in `.github/workflows/ci.yml`; `scripts/local/start-all.ps1` and
   `status.ps1`; `.env.example` (DB URL with its schema, gateway route URL); the README port table,
   service tree and schema list. Its V1 also holds `job_lease` when it has jobs.
9. Its `application.yml` sets the DB timeouts (section 5), and its tests include
   `ArchitectureTest`, `NoRemoteCallInTransactionRulesTest` and `CoordinationSourceRulesTest`.
10. From round 9 on, every event or HTTP endpoint it produces or consumes ships with a Pact
    contract (consumer test writes `contracts/pacts/<consumer>-<provider>.json`, provider test
    verifies it), in the same round ([round 9 brief](docs/next/round-9-brief.md), Part 1). The Pact
    step: add `testImplementation(project(":libs:contract-testing"))` to its `build.gradle.kts`; the
    root build gives every module of `serviceModules` (except the gateway) its `pactConsumerTests`
    task; write the consumer tests (`contract/pact/<Provider>EventsPactTest`, tag `pact-consumer`) and
    `<Self>MessagePactProviderTest` (tag `pact-provider`) as section 10 says, run
    `./gradlew :services:<ctx>-service:pactConsumerTests` and commit the files in `contracts/pacts`
    ([ADR 0033](docs/adr/0033-pact-contract-testing.md), `contracts/README.md`).
11. From round 10 on, its HTTP API is also a `web` contract when the frontend calls it: the frontend's
    `features/<f>/api/<module>.pact.test.ts` (real api function, real zod schema) writes
    `contracts/pacts/web-<ctx>-service.json` through `npm run test:pact`, and the service gets a
    `contract/pact/WebHttpPactProviderTest` (tag `pact-provider`, `@PactFilter` on `Synchronous/HTTP`,
    `@WebMvcTest` with `MockMvcTestTarget`, a mocked `JwtDecoder`, one `@State` per provider state);
    its `<Self>MessagePactProviderTest` filters `Asynchronous/Messages`, because both name the same
    provider ([ADR 0034](docs/adr/0034-frontend-pacts-and-broker.md); `staff-service` in round 10 is
    the example).
12. Growing an existing context instead (round 11: operations' services, fleet's orders; round 12: staff's
    training and managers, banking's market loans and rating, a read-only forecast query in operations) needs none of
    steps 2, 3 or 8: a new migration with the next free number, the new aggregate and its JPA entity, its
    jobs with leases and ADR 0019 rows, the new effect kinds or fields added to section 7, and the same pact
    work as steps 10 and 11. Prefer this when the new rules share the context's language and data; a new
    context is for a new language (round 10's staff, round 13's cargo).
13. `scripts/e2e-smoke.sh` and the `e2e` job of `ci.yml` get the new service too: its port in the health wait, its
    job interval in the job's `.env` (round 13: `8093`, `CARGO_SETTLEMENT_INTERVAL=PT2S`). The integrator does it.

---

## 13. Instructions for AI coding agents (Claude Code)

When you work in this repository:

- **Read this file first.** Then read the target service's `ArchitectureTest` and an existing
  use case end-to-end (e.g. `auth-service` → `RegisterUserService`) and mirror it.
- **Place code by layer rules.** Before creating a class, decide: domain, application port,
  application service, or adapter? If unsure, it is probably an adapter.
- **Never** put Spring/JPA/Jackson/Kafka annotations or imports in `..domain..`.
- **Persistence is JPA only.** Never introduce `JdbcTemplate` or raw JDBC; use Spring Data JPA
  repositories or the `EntityManager` inside `adapter.out.persistence` (section 9).
- **Locking is pessimistic.** Never add `@Version`; lock with `PESSIMISTIC_WRITE` or
  `AdvisoryLocks` (section 5, ADR 0001).
- **Assume many replicas** (section 5, ADR 0019). Coordinate only through the database (row lock,
  advisory xact lock, `SKIP LOCKED`, unique index + `ON CONFLICT`, conditional update); never
  `synchronized`, Java locks or in-memory shared state. Every read-modify-write loads with a lock or
  is a conditional update. Add new lock sites to the inventory in ADR 0019.
- **No network call inside a transaction.** Mark every outbound port that leaves the process with
  `@RemoteCall`; its adapter calls `requireNoTransaction()` first. Call it before the
  `@Transactional` method, never from it. `NoRemoteCallInTransactionRulesTest` fails the build
  otherwise.
- **Scheduled jobs** take a `JobLeases` lease, claim rows with `FOR UPDATE SKIP LOCKED` in small
  mini transactions, re-check in the domain, and release in `finally`; register them with a
  jittered initial delay. No bare `@Scheduled` job.
- **Never** publish to Kafka directly from an application service or controller. Use the
  `DomainEventPublisher` port (backed by the outbox).
- **Never** read another service's database or import another service's classes. Use events,
  or a port with an HTTP adapter that maps the remote model (anti-corruption layer).
- **One aggregate per transaction.** If a use case seems to need two, use an event. The one accepted
  exception is a step that creates a child aggregate from a parent's progress counter (round 11: an order and
  the one aircraft it creates, ADR 0039): lock the parent first, give the child a deterministic id (v5 of the
  parent id and the step number) so a retry cannot create it twice, write both in one mini transaction, and
  document the lock order in ADR 0019.
- **A replica that feeds the daily settlement applies from the next game day** (services, round 11; training
  points, round 12; the cargo demand penalty, round 13): store rows keyed by `effective_from_game_day` (the game day of the source's timestamp + 1),
  insert-if-absent then `PESSIMISTIC_WRITE`, the newer timestamp wins, and the settlement of day `D` reads the
  newest row with `effective_from_game_day <= D`. A settled day is never recomputed.
- **A listener that records a fact and then acts on it** (round 12: banking records the structural profit, then
  judges due forecasts) runs two mini transactions, each idempotent on its own (inbox or insert-if-absent for
  the first, a domain re-check such as `judged_at` for the second), so a redelivery after a crash between them
  completes the second step without repeating the first.
- **Two contexts that settle the same game day run in no fixed order.** Never read another context's result of
  the day being settled; carry it one day later (round 14: cargo in the structural profit).
- **An unnamed CHECK is dropped by its definition** (`pg_get_constraintdef`), never by a guessed name, and the
  migration raises an exception when it does not find exactly the ones it expects (fleet `V9`, research `V3`).
- **Validate in value objects**, not only with Bean Validation on DTOs (DTO validation is for
  request shape; value objects guard domain invariants).
- Name things with the ubiquitous language in section 3. Do not invent synonyms
  (`User` vs `Player` vs `Account` mean different things here).
- For any schema change, add a new Flyway migration; never edit an applied one.
- For event changes, follow section 7 versioning rules.
- **Every new or changed event or service-to-service HTTP endpoint ships with its pacts, in the
  same round and branch** (ADR 0033, section 10): the consumer pact (`contract/pact`, tag
  `pact-consumer`, only the fields the consumer reads, one interaction per variant and per nullable
  field) **and** the provider verification (a `@PactVerifyProvider` method built from the real
  domain event, or a `@State` for HTTP). Run `./gradlew :services:<consumer>:pactConsumerTests` and
  commit the regenerated `contracts/pacts` files; never edit them by hand. A consumer that starts
  reading a field adds it to its pact; an additive field nobody reads needs no pact change.
- **The same holds for the browser** (ADR 0034): a new or changed endpoint the frontend calls ships with
  its `web` interactions in the api module's `<module>.pact.test.ts` (real api function, real zod schema;
  success shape, each mapped error code, each nullable block a screen reads) **and** the provider's
  `@State` in that service's `WebHttpPactProviderTest`. Run `cd frontend/web && npm run test:pact`, commit the
  regenerated `contracts/pacts/web-*.json`, and run `./gradlew :services:<svc>:test --rerun`. When the
  provider fails, fix whichever side is wrong (the schema or the controller); never loosen a matcher to
  make it pass. A pact test never carries its own request helper or schema: when the api function is
  being built on another branch, merge that branch (or wait for its READY file) rather than writing a
  stand-in (round 10: the integrator had to replace two). When a screen starts reading a field, add it
  to that endpoint's interaction in the same change.
- Pact files are generated. The only exception is an integrator who may not run builds: they may
  edit a file by hand to exactly the bytes the generator writes (pact-js: sorted keys, two-space
  indent, LF, no computed key), say so in the commit, and leave the `contracts` CI job to confirm.
- Run `./gradlew build` (unit + ArchUnit tests) before declaring work done. If you add an
  adapter integration test, it must use Testcontainers, not a locally running database.
- Keep pull requests to one bounded context where possible, with a description listing
  aggregates touched and events added/changed.
- When a rule here blocks a reasonable change, propose an ADR instead of breaking the rule.

---

## 14. Roadmap

| Phase | Scope | Status |
|---|---|---|
| 0 | `libs/domain-core`, `libs/outbox`, Kafka (KRaft, `apache/kafka:4.4.0`) in docker-compose, this guide | done |
| 1 | `auth-service` refactored to hexagonal + outbox, publishes `UserRegistered`; ids become UUIDs (migration V2) | done |
| 2 | `player-service` (Player aggregate, consumes `UserRegistered`); Airline and `PlayerRankChanged` deferred ([ADR 0002](docs/adr/0002-player-context.md)) | done |
| 3 | `wallet-service` (Wallet aggregate, currencies, starting balances); credit/debit use cases and their integration events deferred to the phase 5 saga ([ADR 0003](docs/adr/0003-wallet-context.md)) | done |
| 4 | `home-view-service` + gateway JWT validation + React Home page skeleton ([ADR 0004](docs/adr/0004-home-view.md)) | done |
| 5 | 5a `world-service` (game clock, airports; [ADR 0005](docs/adr/0005-world-context.md)) + wallet credit/debit ([ADR 0006](docs/adr/0006-wallet-credit-debit.md)) + profile page ([ADR 0007](docs/adr/0007-frontend-routing-and-profile.md)); 5b `network-service` (routes, saga with wallet; [brief](docs/next/network-service-brief.md)) | 5a world + wallet credit/debit + profile page: done; 5b network-service (routes, saga, timeout and refund; [ADR 0008](docs/adr/0008-network-context.md)): done |
| 6 | 6a `fleet-service` (aircraft catalogue, purchase saga with wallet, cabin, assignment to routes, wear and checks; [ADR 0011](docs/adr/0011-fleet-context.md)); later: notifications/badges, store, rewards, social | 6a fleet-service: done |
| 5c | Hubs and route buying: World airport markets and browser, Network hubs, paid audits and discounted route prices, Home hubs, frontend hubs and airport browser ([ADR 0014](docs/adr/0014-airport-markets-and-home-hubs.md) to [0016](docs/adr/0016-frontend-hubs-and-airport-browser.md); [brief](docs/next/hubs-route-buying-brief.md)) | done (fast checks: `./gradlew build`, frontend tests and build); end-to-end check pending in CI (`e2e` job) |
| 5d | Multi-instance hardening (round 5): outbox relay with mini transactions, leases, bounded retries and `DEAD` ([ADR 0018](docs/adr/0018-outbox-relay-mini-transactions.md)); database-only coordination, job leases, no remote call in a transaction, DB timeouts ([ADR 0019](docs/adr/0019-database-coordination-and-job-leases.md)); frontend on React Query + zod (section 6); [brief](docs/next/multi-instance-hardening-brief.md) | done (merged; builders' fast checks green; Testcontainers suites and `e2e` pending in CI) |
| 6b | Delivery delay, selling aircraft, weekly calendar (round 6; [ADR 0020](docs/adr/0020-delivery-delay-and-selling-aircraft.md), [0021](docs/adr/0021-weekly-calendar.md), [0022](docs/adr/0022-frontend-delivery-sale-calendar.md); [brief](docs/next/round-6-brief.md)) | done (merged; builders' fast checks green; Testcontainers suites and the extended `e2e` pending in CI) |
| 7 | Operations and revenue (round 7): `operations-service` with demand, fares, flights from the weekly calendar, daily settlement through the wallet, paid simulations and audits ([ADR 0017](docs/adr/0017-operations-context.md)); market sizes on `RouteOpened`, supply fields on `AircraftAssigned`, Home daily result ([ADR 0023](docs/adr/0023-operations-upstream-and-home.md)); `/operations` page and Home profit chip ([ADR 0024](docs/adr/0024-frontend-operations.md)); [brief](docs/next/round-7-brief.md) | done (merged; builders' fast checks green; Testcontainers suites and the extended `e2e` pending in CI) |
| 7c | Wallet cash flow: history of the player's money movements (keyset pages, categories) and a period summary, read-only over `wallet_request` ([ADR 0025](docs/adr/0025-wallet-cash-flow.md)); game-day grouping, forecast and frontend page deferred | done (wallet fast checks green; `CashFlowIntegrationTest` pending in CI) |
| 8 | Research and loans (round 8): `research-service` (R&D tree, daily R$ budget, the Lab; [ADR 0026](docs/adr/0026-research-context.md)), `banking-service` (five banks, daily rates, express loans, weekly installments; [ADR 0027](docs/adr/0027-banking-context.md)), aircraft unlocks in fleet and study discounts in operations, wallet categories `loans` and `research` ([ADR 0028](docs/adr/0028-research-upstream-unlocks-and-discounts.md)); `/research` and `/bank` pages ([ADR 0029](docs/adr/0029-frontend-research-and-bank.md)); [brief](docs/next/round-8-research-loans-brief.md) | done (merged; builders' fast checks green; Testcontainers suites and the extended `e2e` pending in CI) |
| 9 | Pact contracts between the services: `libs/contract-testing`, 37 committed V4 pact files in `contracts/pacts`, CI job `contracts` ([ADR 0033](docs/adr/0033-pact-contract-testing.md)); `progression-service` (stars from the seven-day average structural profit, tiers, daily ranking, research characteristic points; [ADR 0030](docs/adr/0030-progression-context.md)); loan charges and the structural profit, spending level and passenger characteristics in operations, `banking.LoanTermsChanged`, Home standing and seven-day strip ([ADR 0031](docs/adr/0031-operations-banking-home-progression-upstream.md)); `/standing` page and the operations characteristics panel ([ADR 0032](docs/adr/0032-frontend-progression.md)); [brief](docs/next/round-9-brief.md) | done (merged; builders' fast checks green; the `contracts` job, Testcontainers suites and the extended `e2e` pending in CI) |
| 10 | Frontend pacts (pact-js 17.1.4, consumer `web`, 172 interactions in 12 `web-*.json` files, no broker) and the first replacements of hand-written contract tests ([ADR 0034](docs/adr/0034-frontend-pacts-and-broker.md)); `staff-service` (8092: jobs per asset, agency and permanent workers, hiring, daily payroll; [ADR 0035](docs/adr/0035-staff-context.md)) and the payroll in the structural profit, loan term extension, wallet `staff` category ([ADR 0036](docs/adr/0036-payroll-and-loan-extension.md)); `/staff`, extend control, payroll column ([ADR 0037](docs/adr/0037-frontend-staff-and-loan-extension.md)); Node 24; [brief](docs/next/round-10-brief.md) | done (merged; builders' fast checks green; the `contracts` job with npm, Testcontainers suites and the extended `e2e` pending in CI) |
| 11 | Twelve passenger services in operations (settings −2..+2 from the next game day, points into the characteristics, a cost per passenger) and the `SERVICES` research track ([ADR 0038](docs/adr/0038-services.md)); multiple-aircraft orders (1 to 10, one debit, a fulfilment job creating one aircraft per mini transaction) with a purchase discount whose cap research raises ([ADR 0039](docs/adr/0039-multiple-aircraft-orders.md)); `/services`, the order quantity and the Home crisis card ([ADR 0040](docs/adr/0040-frontend-services-orders-crisis.md)); no new service; [brief](docs/next/round-11-brief.md) | done (merged; builders' fast checks green; the `contracts` job, Testcontainers suites and the extended `e2e` pending in CI) |
| 12 | Staff training (levels, four areas, gauges into characteristic points) and managers, `staff.TrainingPointsChanged` into operations ([ADR 0041](docs/adr/0041-staff-training-and-managers.md)); financial-markets loans with a C to AAA rating judged on the player's structural-profit forecast eight days ahead, and the structural forecast by column in operations ([ADR 0042](docs/adr/0042-market-loans-rating-and-forecast.md)); `/staff` training and managers, `/bank` market loans, rating and forecast ([ADR 0043](docs/adr/0043-frontend-training-market-loans-forecast.md)); one provider state per variant (P12); no new service; [brief](docs/next/round-12-brief.md) | done (merged; builders' module builds and pact runs green; the `contracts` job, Testcontainers suites and the extended `e2e` pending in CI) |
| 13 | `cargo-service` (8093): cargo markets on the player's routes, freight aircraft from fleet, cargo rates, six cargo services and two cargo characteristics, a daily cargo result through the wallet, a passenger-demand penalty into operations; the cargo research track; staff research perks (hiring and training discounts, manager cover) as general research effects into staff ([ADR 0044](docs/adr/0044-cargo-context.md), [0045](docs/adr/0045-cargo-upstream-and-staff-perks.md)); `/cargo`, freighters in the fleet forms, the perks line ([ADR 0046](docs/adr/0046-frontend-cargo.md)); [brief](docs/next/round-13-brief.md) | done (merged; the backend builders' module builds and pact runs green, the frontend's last full test run not clean; the `contracts` job, Testcontainers suites and the extended `e2e` pending in CI) |
| 14 | Cargo and weekly taxes (brackets, a cargo credit, instalments by research) in the structural profit and the forecast (ADR 0047); the cargo day event, belly cargo, the cargo bonus research, cargo on Home (ADR 0048); frontend (ADR 0049); no new service; [brief](docs/next/round-14-brief.md) | next (brief) |
| – | Upgrade Spring Boot 3.3 → current supported line; switch JWT to asymmetric keys | |
