# Feature inventory: what the reference game does vs what we have

> Status: **research notes**, written before round 4. Copy this file to `docs/next/feature-inventory.md`.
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
| Managing my finances | 8 | accounting, cash flow, bank loans, crisis management, the Lab | market loans, express-loan tutorial, cash-flow forecast |
| Managing my airline and strategy | 12 | maintenance, ranking, stars/characteristics, low-cost, premium, cargo | AM Gold subscription, airline profile, customise airline, prototypes, mobile maintenance pages |
| Improving characteristics (R&D) | 4 | general research, services research | "adapt my services", web tutorial |
| Managing my staff | 5 | manage, hire, train, workers distribution | agency-workers penalty and bonuses |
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
| 6 | **Buying and leasing aircraft** | New aircraft: expensive, custom seats, discount for buying several together, delivery takes time that can be skipped with premium currency. Leases: cheap start, weekly payment, fixed seats. No per-hub limit stated. | partial: buy only, delivery instant | 6b (delivery delay; leasing later) |
| 7 | **Seat layout** | Premium seats take more room than economy; first class most. Layout should match route demand. | done (6a) | – |
| 8 | **Weekly schedule** | Each aircraft has a weekly calendar. Keep usage above 90 %. Flights of 6, 8, 12 or 24 hours fill a day without gaps. Idle aircraft earn nothing but still cost wages. A typical-week chart compares offer and demand by colour. | partial: weekly rotation count only | 6b |
| 9 | **Remaining demand** | Demand minus seats offered. Keep it positive but small (about 5 to 10 % above supply). Negative means empty seats. | none | 7 |
| 10 | **Ticket prices and the internal audit** | Price per route and class. The internal audit estimates the ideal price (highest turnover if all demand is carried) with date and a reliability that fades. A price simulator tests a price for a fee (a premium variant costs extra). Changing a price costs a few thousand dollars. | none (phase 7 brief says free simulation: **change to paid**) | 7 |
| 11 | **Per-flight "other costs"** | Rise with empty seats, wear, flight time and aircraft price; depend on an expenses setting. | none | 7 |
| 12 | **Accounting** | Headline number is the daily structural profit: previous day's flight income minus payroll and maintenance, minus one seventh of each weekly charge (rent, loan repayments, alliance tax, last tax). A 7-day average of it sets stars and ranking. Taxes are charged weekly. | none | 7 |
| 13 | **Maintenance** | Wear is a percentage; repair only above 10 %. Age rating 1 to 5 rises each month and speeds wear. Check A resets wear; Check D resets wear and age. Above about 80 % wear flights cannot take off; near 99 % the aircraft is grounded. Daily maintenance cost is the last 60 days of checks divided by 60. | done (6a), except the daily cost | 7 |
| 14 | **Second-hand market** | Players auction aircraft to each other: reserve between scrap value and list price, instant-buy price, minimum 2 hours, fee up to 5 % on success, daily purchase limit. | none | 6b+ (selling first) |
| 15 | **Staff** | Buying hubs, routes and aircraft brings in agency (temporary) workers, who are costly. The player hires them permanently (one-off cost, big daily saving), then trains them (five areas, many courses) to unlock characteristic bonuses. Workers are spread per hub, route and aircraft. | none | later (phase 9) |
| 16 | **Research (R&D) and services** | Research unlocks banks, bigger marketing teams (cheaper audits), price-simulation offices, hiring perks, cargo, services (each with two levels). Over 500 research projects and 200 services in the game. Costs and times were not stated. | none | later (phase 10) |
| 17 | **Strategies** | Low-cost: hub near a big city, audit regional hubs for low taxes, many economy seats, moderate fares. Premium: heavy-traffic hub, more first/business, higher fares, train staff, luxury services. Cargo: separate income, needs research. | none | later |
| 18 | **Stars, characteristics, ranking** | Stars come from the 7-day average structural profit; they drop if it drops. Passenger characteristics (0 to 1000, expenses -500 to +500) each give a bonus for a route type or class. The ranking is the 7-day average, refreshed at midnight, with airline value and stars. | none (Prestige currency exists, unused) | 8 |
| 19 | **Loans** | Banks lend with daily-changing rates; the player picks the term (sets weekly payment); can repay part or all early or extend in one-week steps. Market loans are separate. | none | later |
| 20 | **The Lab** | Converts unused research currency into dollars. Rates and limits were not stated. | none | later |
| 21 | **Currencies** | Dollars (bank account), premium coins (skip waits; bought in a shop), TravelCards (bonus currency from a daily wheel; spent in a workshop), research dollars (daily credit). | partial: Cash, Credits, Prestige, Research points exist as balances | later |
| 22 | **Dashboard** | Finances (yesterday), ranking trend, results trend; subscriber extras: loans, next departures, turnover trend, live flights map. | partial (Home) | 7 and 8 |
| 23 | **Maps** | Finder map: unlocks after the first silver star; pick a hub, a reference aircraft and a round-trip time, and see every reachable airport, then audit or buy. Expansion map: all airports; purchases are blocked when airports are too close or neither end is a hub. | none (we have a globe of own routes) | later |
| 24 | **Gazette** | After about 10 days of play the player gets news events with choices, each tied to a bonus (cash now or a temporary discount). The choice is final. | none | later |
| 25 | **Alliances** | Up to 50 members; director plus custom roles; chat; a weekly tax. | none | later (social) |
| 26 | **Tycoon (fast) mode** | Game time runs about seven times faster than real time; real-time things (delivery, news) stay real. | done: world clock speed is configurable (ADR 0005) | – |
| 27 | **Starting position** | The player starts with a large cash balance and picks a first hub. | partial: 5,000,000 cash, no hub | **round 4** |
| 28 | **Agenda and objectives** | Not read (page failed). | none | read before building |
| 29 | **Crisis management** | Just a list of recovery tips, not a mechanic. | – | – |

## What this means for the roadmap

1. **Round 4: hubs, the destination picker, paid audits and subsidised route prices** (features
   1 to 5, 27).
2. **6b**: delivery delay, selling, weekly calendar (6, 8, 14).
3. **7**: demand, fares, paid simulation, daily settlement, daily profit on Home (9 to 13, 22).
4. **8**: stars, characteristics, ranking, agenda (18, 28 after reading it).
5. Later: staff (15), research and services (16, 17), loans and the Lab (19, 20), shop and
   currencies (21), Gazette (24), alliances (25), maps (23).
