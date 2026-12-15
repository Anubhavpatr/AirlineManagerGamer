# Feature inventory: what the reference game does vs what we have

> Status: **research notes**, written before round 4; statuses of rows 16, 18 to 22 and rows 30 to
> 42 updated after round 8, rows 12, 18, 22 and 42 to 45 after round 9, rows 12, 15, 36 and 45 after round 10 (staff), rows 15, 29, 35 to 38, 40, 41 and 45 and the reading coverage after the round 10 integration, rows 15, 35, 36, 40 and 41 after the round 11 integration (2026-12-15); phases of rows 15, 29, 35 to 41
> and 45 set by the round 10 brief (all on 2026-12-14). Staff pages (row 15) were read in depth for
> round 10: see `docs/next/round-10-brief.md`, Sources; pages `886` and `827` failed (HTTP 500) then and
> loaded on the round 11 re-read (see `docs/next/round-11-brief.md`, Sources), with `841`, `903`, the training,
> agency-workers penalty and multiple-purchase pages. Copy this file to `docs/next/feature-inventory.md`.
> Source: Playrion's *Airlines Manager* Help Center (https://help.airlines-manager.com/?lang=en)
> and the LevelWinner beginner's guide. Everything below is in **our own words**. Our formulas,
> numbers, names, wording and look stay our own: copy no text, numbers, screens or names.
> "Read" means the article text was fetched and summarised. "Not read" means the page failed to
> load, is video-only, or was skipped; do not build on those without reading them first.

## Reading coverage

| Category | Articles | Read | Not read |
|---|---|---|---|
| Managing my airline network | 13 | how the network works, open a route, hubs, schedule, typical week, buy/lease, your aircraft, scheduling tutorial (video stub) | "opening a route according to my strategy" tutorial (failed twice), "good choices when buying an aircraft" tutorial (failed), mobile duplicates |
| Ensuring profitability (marketing) | 4 | prices and demand, internal audit, route-rates tutorial (video stub) | mobile duplicate |
| Managing my finances | 8 | accounting, cash flow, bank loans (re-read in round 11), market loans (round 11, re-read in round 12), crisis management, the Lab, cash-flow forecast (round 12) | express-loan tutorial |
| Managing my airline and strategy | 12 | maintenance, ranking, stars/characteristics, low-cost, premium, cargo | AM Gold subscription, airline profile, customise airline, prototypes, mobile maintenance pages |
| Improving characteristics (R&D) | 4 | general research, services research, "adapt my services" (round 10 and 11), how research works (round 11) | web tutorial |
| Managing my staff | 5 | manage, hire, train, workers distribution, agency-workers penalty and bonuses (round 10 and 11) | – |
| Dashboard | 6 | homepage widgets, Finder map, Expansion map | agenda and objectives (failed), mobile duplicates |
| Currencies | 4 sub-categories | Dollars, AM Coins, TravelCards, Research Dollars category pages (titles and previews only) | the articles inside them |
| Game presentation and FAQ | 7 | presentation, Tycoon mode, second-hand market | FAQ, painter/livery, roadmap 2020 |
| Alliances | 3 + 1 category | members and roles | wall, general chat, the "professional mode" category |
| Gazette | 1 | the Gazette | – |
| Video tutorials | – | not read (video) | all |

## Features

Status column: **done** = in our repo now; **partial**; **none**. Phase = where it belongs in our
roadmap (round 4 = hubs and route buying).

| # | Feature | What the source says (our words) | Our repo | Phase |
|---|---|---|---|---|
| 1 | **Hub** | Routes start from a hub, an airport the player owns. The first hub is free, chosen at the start. Hub prices depend on the airport's passenger traffic (busier costs more). A hub shows its yearly passengers, which aircraft categories it accepts (set by its runway), total route kilometres and taxes. Aircraft outside the accepted categories cannot use it. Aircraft can be moved only between your own hubs. | none: routes start at any airport | **round 4** |
| 2 | **Opening a route** | Choose a destination on a world map by country or from a country drop-down, with filters for route category, price and distance. Minimum distance 100 km. A route's category must be at least the aircraft's, and the aircraft's range must cover it. | partial: free-text airport search, any pair | **round 4** (our picker: continent, country, airports) |
| 3 | **Route price and subsidies** | Routes show more than one price: the gross price and a lower price after subsidies. Each route you open reduces the subsidies, so prices climb toward gross. The advice when that happens is to buy a new hub. The base price is not given. | partial: flat price (base + per km) | **round 4** |
| 4 | **External audit** | Before buying a route the player can audit it: traffic as stars (with the exact number on hover), airport tax per flight, demand per passenger class. R&D (bigger marketing teams) lowers audit costs, so an audit costs money. The tax information needs an audit. | none | **round 4** (paid) |
| 5 | **Airport information** | Per airport: yearly passengers, category from runway length, taxes (tax grows with airport size, not with distance or passengers on board). Over 2,600 real airports. | partial: runway and category only, about 100 airports | **round 4** |
| 6 | **Buying and leasing aircraft** | New aircraft: expensive, custom seats, discount for buying several together, delivery takes time that can be skipped with premium currency. Leases: cheap start, weekly payment, fixed seats. No per-hub limit stated. | partial: buy only (delivery delay since round 6; the discount for several aircraft since round 11, row 38) | 6b (delivery delay; leasing later) |
| 7 | **Seat layout** | Premium seats take more room than economy; first class most. Layout should match route demand. | done (6a) | – |
| 8 | **Weekly schedule** | Each aircraft has a weekly calendar. Keep usage above 90 %. Flights of 6, 8, 12 or 24 hours fill a day without gaps. Idle aircraft earn nothing but still cost wages. A typical-week chart compares offer and demand by colour. | partial: weekly rotation count only | 6b |
| 9 | **Remaining demand** | Demand minus seats offered. Keep it positive but small (about 5 to 10 % above supply). Negative means empty seats. | none | 7 |
| 10 | **Ticket prices and the internal audit** | Price per route and class. The internal audit estimates the ideal price (highest turnover if all demand is carried) with date and a reliability that fades. A price simulator tests a price for a fee (a premium variant costs extra). Changing a price costs a few thousand dollars. | none (phase 7 brief says free simulation: **change to paid**) | 7 |
| 11 | **Per-flight "other costs"** | Rise with empty seats, wear, flight time and aircraft price; depend on an expenses setting. | none | 7 |
| 12 | **Accounting** | Headline number is the daily structural profit: previous day's flight income minus payroll and maintenance, minus one seventh of each weekly charge (rent, loan repayments, alliance tax, last tax). A 7-day average of it sets stars and ranking. Taxes are charged weekly. | partial (round 10): structural profit = revenue − costs − loan charges − payroll, on the results API and Home ([ADR 0036](../adr/0036-payroll-and-loan-extension.md)); rent and taxes not included (no rent yet) | 7 |
| 13 | **Maintenance** | Wear is a percentage; repair only above 10 %. Age rating 1 to 5 rises each month and speeds wear. Check A resets wear; Check D resets wear and age. Above about 80 % wear flights cannot take off; near 99 % the aircraft is grounded. Daily maintenance cost is the last 60 days of checks divided by 60. | done (6a), except the daily cost | 7 |
| 14 | **Second-hand market** | Players auction aircraft to each other: reserve between scrap value and list price, instant-buy price, minimum 2 hours, fee up to 5 % on success, daily purchase limit. | none | 6b+ (selling first) |
| 15 | **Staff** | Buying hubs, routes and aircraft brings in agency (temporary) workers, who are costly. The player hires them permanently (one-off cost, big daily saving), then trains them (five areas, many courses) to unlock characteristic bonuses. Workers are spread per hub, route and aircraft. | **done (round 10, backend)**: staff-service: jobs per hub, route and aircraft, agency workers fill what permanent staff do not, hiring (one-off cost, a wallet saga with refund of any excess), retirement of idle staff, a daily payroll debited per game day with refused days carried, the payroll in the structural profit, cash-flow category `staff` ([ADR 0035](../adr/0035-staff-context.md), [ADR 0036](../adr/0036-payroll-and-loan-extension.md)); **done (round 12, backend)**: training and managers: levels (recruit, entry and professional per area, manager) with their own wages, four training areas, a training saga through the wallet (capped at the eligible workers, excess refunded; timeout), gauges turning headcounts into up to 150 characteristic points (`staff.TrainingPointsChanged` into the operations characteristics from the next game day), managers covering 40 workers each for a payroll saving, a surcharge past the ratio ([ADR 0041](../adr/0041-staff-training-and-managers.md)); deferred: the training and managers screens (frontend agent), staff research (row 36), workers per hub and route on screen, any penalty for unpaid payroll. **Frontend done (round 10)**: `/staff` with jobs by asset kind, hire (polled until settled) and retire ([ADR 0037](../adr/0037-frontend-staff-and-loan-extension.md)) | **10** (agency workers, hiring, payroll); training and managers **12** ([round 12 brief](round-12-brief.md) Part 1) |
| 16 | **Research (R&D) and services** | Research unlocks banks, bigger marketing teams (cheaper audits), price-simulation offices, hiring perks, cargo, services (each with two levels). Over 500 research projects and 200 services in the game. Costs and times were not stated. | **done (round 8, research part)**: research-service with a general track (bank, Lab, marketing teams, marketing offices, cargo flag, bonus) and an aircraft track, paid in R$ from a daily budget ([ADR 0026](../adr/0026-research-context.md)); services and staff research deferred (rows 35, 36); **round 11**: the `SERVICES` track (24 items unlocking ±2 settings) and fleet purchasing items `GEN-FLEET-1..3` (`PURCHASE_DISCOUNT_CAP_BP`) ([ADR 0038](../adr/0038-services.md)); deferred: the services bonus item and second-level services research | 8, 11 |
| 17 | **Strategies** | Low-cost: hub near a big city, audit regional hubs for low taxes, many economy seats, moderate fares. Premium: heavy-traffic hub, more first/business, higher fares, train staff, luxury services. Cargo: separate income, needs research. | none | later |
| 18 | **Stars, characteristics, ranking** | Stars come from the 7-day average structural profit; they drop if it drops. Passenger characteristics (0 to 1000, expenses -500 to +500) each give a bonus for a route type or class. The ranking is the 7-day average, refreshed at midnight, with airline value and stars. | **done (round 9)**: stars 0–10 from the seven-day average structural profit (lost when it falls), tiers NONE/REGIONAL/CONTINENTAL/GLOBAL, a daily ranking snapshot with a tier filter, characteristic points from research allocated by the player (steps of 10, at most 300), five passenger characteristics derived per game day with demand and extras bonuses, spending level −500..+500 ([ADR 0030](../adr/0030-progression-context.md), [ADR 0031](../adr/0031-operations-banking-home-progression-upstream.md)); deferred: airline value column (row 43), `SAFETY` bonuses (row 44), unlocks by stars (row 23), services and staff as point sources (rows 35, 36), star hysteresis | **9** |
| 19 | **Loans** | Banks lend with daily-changing rates; the player picks the term (sets weekly payment); can repay part or all early or extend in one-week steps. Market loans are separate. | **done (round 8)**: five banks, daily rates, express loans, weekly installments on game time, partial and full repayment ([ADR 0027](../adr/0027-banking-context.md)); we built **shortening** the term, the source describes **extending** it (open point for round 10); market loans deferred (row 37) | 8 |
| 20 | **The Lab** | Converts unused research currency into dollars. Rates and limits were not stated. | **done (round 8)**: one conversion per game day, daily rate 0.5 to 1.0, range by Lab level ([ADR 0026](../adr/0026-research-context.md)); bonus currency for a better rate deferred (row 36) | 8 |
| 21 | **Currencies** | Dollars (bank account), premium coins (skip waits; bought in a shop), TravelCards (bonus currency from a daily wheel; spent in a workshop), research dollars (daily credit). | partial: Cash, Credits, Prestige, Research points exist as balances | later |
| 22 | **Dashboard** | Finances (yesterday), ranking trend, results trend; subscriber extras: loans, next departures, turnover trend, live flights map. | partial (Home): yesterday's finances, the last seven days' profit and structural profit, stars and the last seven ranking positions (round 9, ADR 0031); subscriber extras not planned | 7 and 8 |
| 23 | **Maps** | Finder map: unlocks after the first silver star; pick a hub, a reference aircraft and a round-trip time, and see every reachable airport, then audit or buy. Expansion map: all airports; purchases are blocked when airports are too close or neither end is a hub. | none (we have a globe of own routes) | later |
| 24 | **Gazette** | After about 10 days of play the player gets news events with choices, each tied to a bonus (cash now or a temporary discount). The choice is final. | none | later |
| 25 | **Alliances** | Up to 50 members; director plus custom roles; chat; a weekly tax. | none | later (social) |
| 26 | **Tycoon (fast) mode** | Game time runs about seven times faster than real time; real-time things (delivery, news) stay real. | done: world clock speed is configurable (ADR 0005) | – |
| 27 | **Starting position** | The player starts with a large cash balance and picks a first hub. | partial: 5,000,000 cash, no hub | **round 4** |
| 28 | **Agenda and objectives** | Not read (page failed). | none | read before building |
| 29 | **Crisis management** | Just a list of recovery tips, not a mechanic. | – | **11** (Home crisis card when the seven-day average is negative, our design; round 11 brief Part 3) |

### Added after round 8 (2026-12-14)

| # | Feature | What the source says (our words) | Our repo | Phase |
|---|---|---|---|---|
| 30 | **Research (R&D tree)** | General research has levels; a level opens after several researches of the open levels; a bonus research closes each level. | **done** (round 8): four general levels, chains per kind, bonus needs every item of its level, one active research, real-time durations | 8 |
| 31 | **Banks** | A starter bank is free, the others are unlocked by general research; each has a daily rate band and a borrowing maximum. | **done** (round 8): MINIBANK plus four banks unlocked by `GEN-BANK-1..4` | 8 |
| 32 | **Express loans** | Any amount up to the bank's maximum, a chosen period, charges added, weekly payment = total / period, repay part or all, change the term in one-week steps. | **done** (round 8) except term **extension** (we shorten; see row 19) | 8 |
| 33 | **Aircraft unlocks** | Aircraft research unlocks models for the catalogue, two branches by manufacturer origin. | **done** (round 8): nine gated models, branches WEST and EAST, order refused with `fleet.model_locked` until researched ([ADR 0028](../adr/0028-research-upstream-unlocks-and-discounts.md)) | 8 |
| 34 | **Study discounts** | Bigger marketing teams make audits cheaper; marketing offices make price simulations cheaper. | **done** (round 8): audit discount up to 40 %, simulation up to 60 %, shown struck through in the UI | 8 |
| 35 | **Services research** | Services are unlocked by research and switched on in a Services page, five options each. | **done (round 11, backend)**: twelve passenger services in three groups (ground, cabin, partners) in operations, settings −2..+2 applied from the next game day, one change per service per game day, free; each step adds points to a characteristic, takes points from `VALUE_FOR_MONEY` and costs CASH per passenger (line costs floored at 0); ±2 locked until one of 24 `SERVICES`-track researches (`SERVICE_UNLOCK`) is done; `GET/PUT /api/operations/services`, the catalogue, the `services` part of the characteristics ([ADR 0038](../adr/0038-services.md)); deferred: cargo services (13, row 37), the services bonus item, a second, better research level per service, services in the airline value (row 43) | **11**: twelve passenger services in operations (settings −2..+2, ±2 unlocked by a services research track, characteristic points and a cost per passenger; round 11 brief Part 1); cargo services 13. **Frontend done (round 11)**: `/services` with five-step controls, locks, cooldown and effect previews ([ADR 0040](../adr/0040-frontend-services-orders-crisis.md)) |
| 36 | **Staff research** | Research brings hiring and staff perks. | none (deferred: the staff context exists since round 10, row 15; no staff research effects yet) | 13 (moved by the round 12 brief: general-research perks into staff) |
| 37 | **Cargo** | Cargo research unlocks freight aircraft and cargo services; cargo has its own characteristics. | partial: the `GEN-CARGO-1` flag is stored and published, no cargo aircraft or revenue | 13 (moved by the round 11 brief) |
| 38 | **Multiple-purchase discount** | Buying several aircraft at once gives a growing discount up to a cap that research raises. | **done** (round 11, fleet): orders of 1 to 10 aircraft of one model, 150 bp per extra aircraft up to a 600 bp cap that `GEN-FLEET-1..3` raise to 800 / 1,000 / 1,200; one debit for the total, then one aircraft per fulfilment step ([ADR 0039](../adr/0039-multiple-aircraft-orders.md)); the frontend quantity control is ADR 0040 | 11 |
| 39 | **Lab bonus currency** | A bonus currency buys a better Lab rate. | none (deferred) | not planned (needs a bonus currency, row 21) |
| 40 | **Financial-markets loans** | A second loan type rated by how well the player forecasts the structural profit 8 days ahead. | **done (round 12, backend)**: market loans on every unlocked bank (`kind` `MARKET`, the express saga and installments), a credit rating C..AAA (score 0..69, start BB) judged once per loan on the forecast of the structural profit of game day `today + 8`, capacities over all banks and rate adjustments, one unjudged forecast at a time, `GET /api/banking/rating`, `/market-quote`, `POST /market-loans` ([ADR 0042](../adr/0042-market-loans-rating-and-forecast.md)); frontend pending (round 12 Part 3) | **12** ([round 12 brief](round-12-brief.md) Part 2: market loans, a seven-step rating from C to AAA judged on the forecast of the structural profit eight game days ahead, our bands and capacities) |
| 41 | **Cash-flow forecast and crisis management** | A forecast of the coming cash movements; crisis management is a list of recovery tips. | partial: cash-flow history and summary (ADR 0025); **crisis card on Home done (round 11, [ADR 0040](../adr/0040-frontend-services-orders-crisis.md))**; **structural forecast done (round 12, backend)**: `GET /api/operations/forecast`, turnover, flight costs, loan charges, payroll and structural profit for yesterday (actual once settled), today, tomorrow and the market-loan day ([ADR 0042](../adr/0042-market-loans-rating-and-forecast.md)); the other columns and the frontend pending | **12**: the structural columns (turnover, flight costs, loan charges, payroll, structural profit) for yesterday, today, tomorrow and the market-loan day; 13: purchases and sales, taxes, miscellaneous |
| 42 | **Loan repayments in the structural profit** | One seventh of each weekly repayment counts against each day's structural profit. | **done (round 9)**: Operations stores `loanCharges` on each daily result and publishes `structuralProfit` (ADR 0031) | 9 |

### Added after round 9 (2026-12-14)

| # | Feature | What the source says (our words) | Our repo | Phase |
|---|---|---|---|---|
| 43 | **Airline value** | The ranking shows each airline's value next to its average. | none (deferred: no airline profile or valuation yet) | later |
| 44 | **Safety characteristic** | Safety is one of the passenger characteristics. | partial: `SAFETY` is 500 plus the services points (crew ratio, safety audits; round 11, [ADR 0038](../adr/0038-services.md)), no research points and no bonus | later |
| 45 | **Loan term extension** | A loan's term can be extended in one-week steps without lowering the rate. | **done (round 10)**: `POST /api/banking/loans/{loanId}/extend` in whole weeks up to the bank's longest term, extra charges for the extra weeks, shortening kept ([ADR 0036](../adr/0036-payroll-and-loan-extension.md)); "Extend the term" on `/bank` ([ADR 0037](../adr/0037-frontend-staff-and-loan-extension.md)). Page `886`, re-read in round 11, says due dates move in one-week steps without a lower rate and still names no direction | **10**: extension offered, shortening kept (round 10 brief B2) |

## What this means for the roadmap

1. **Round 4: hubs, the destination picker, paid audits and subsidised route prices** (features
   1 to 5, 27).
2. **6b**: delivery delay, selling, weekly calendar (6, 8, 14).
3. **7**: demand, fares, paid simulation, daily settlement, daily profit on Home (9 to 13, 22).
4. **8** (done): research, the Lab, banks and express loans, aircraft unlocks, study discounts
   (16, 19, 20, 30 to 34).
5. **9** (done): Pact contracts between the services; stars, characteristics, spending level, ranking,
   loan charges in the structural profit (18, 42); agenda after reading it (28).
   Deferred from 9: airline value (43), safety (44).
6. **10** ([brief](round-10-brief.md)): pact-js for the frontend; staff (agency workers, hiring,
   retirement) and the daily payroll in the structural profit (15, 12); loan term extension (45).
7. **11** (done): services and the Services page (35), the multiple-purchase discount (38), a Home crisis
   card (29, 41).
8. **12** ([brief](round-12-brief.md)): staff training and managers (15), market loans and the rating (40),
   the structural forecast (41). **13**: cargo (37), staff research perks (36), the forecast's other columns.
9. Later: strategies (17), shop and currencies (21) with the Lab bonus currency (39), Gazette (24),
   alliances (25), maps (23), airline value (43), safety bonuses (44).
