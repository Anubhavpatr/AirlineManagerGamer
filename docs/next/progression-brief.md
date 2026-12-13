# Brief: progression (phase 8): stars, characteristics, ranking, agenda and airline profile

> Status: **background**; the frozen contract for this phase (now round 9) is `docs/next/round-9-brief.md`, which wins where they differ. Phase 8 starts after phase 7 (operations and revenue,
> `docs/next/operations-revenue-brief.md`, ADR 0017) is merged, because everything here is fed by
> the daily result. Read `ARCHITECTURE.md` (sections 3, 5, 6, 7, 12, 13), ADR 0002 (player),
> ADR 0006 (wallet), ADR 0014 to 0017 and `docs/next/feature-inventory.md` first.
> ADR numbers: the next free ones after phase 7 and 6b. **0018 and 0019 are taken** (round 5:
> outbox relay, database coordination) and 0020 to 0022 go to round 6 (phase 6b). In this brief,
> read "ADR 0018" as **ADR 0023** (progression context), "ADR 0019" as **ADR 0024** (player
> airline and Home amendments) and "ADR 0020" as **ADR 0025** (frontend), except where it plainly
> means the round 5 ADRs. The integrator confirms them at kickoff.

## Why

From phase 7 on, a player earns or loses money every game day, but nothing tells them how well
they are doing compared with yesterday or with other players, and nothing suggests what to do
next. Phase 8 turns the daily result into **standing** (stars and a ranking), gives the airline an
identity (name, description, logo) and a public profile, adds **characteristics** that later
research and services will raise, and adds an **agenda** of objectives with rewards.

## Sources

Read for this brief with WebFetch on 2026-12-12 (Playrion's *Airlines Manager* Help Center).
Summarised in our own words; we copy no text, numbers, names or visuals. Our formulas, numbers,
names and look are our own.

| Page | Loaded? | What we took from it (our words) |
|---|---|---|
| `stars-characteristics` | yes, first try | Stars follow the average of the daily structural profit over the last seven days, and are lost again when that average falls. There are several passenger characteristics, each 0 to 1000, each suited to a kind of route or airline (long haul, short haul, luxury, low-cost), plus an expenses scale from −500 to +500 where lower spending lowers per-flight costs, and two cargo characteristics. They come from services, some research and some objectives, and each gives a bonus. No thresholds or bonus sizes are given. |
| `general-ranking` | yes, first try | Players are ranked by the same seven-day average. The ranking is refreshed once a day at midnight and shows position, airline name, airline value (all assets), the average and the stars, with a filter by star tier. |
| `agenda` | yes, first try | New players get a short tutorial agenda that walks through the features; once finished it is replaced by a long agenda of development objectives. Objectives pay rewards in the main currency, research currency or premium currency, and each has a details view. No deadlines are mentioned. |
| `how-does-my-accounting-work` | yes, first try | The daily structural profit is yesterday's flight income minus payroll and maintenance, minus a seventh of each weekly charge (rent, loan repayments, alliance tax, the last tax paid). It is the amount that can be spent each day without going into the red. There is also airline value (resale value of all assets), weekly flight profit, a ledger by day, week or month, and a progressive weekly tax. |
| `my-airlines-profile` | yes, first try | Other players can see an airline's stars and rank, its managers' names, a description, its characteristics, a network map, counts of routes, hubs and aircraft, the aircraft list, creation date and last visit, airline value and balance, and how far its services are developed. |
| `customize-your-airline` | yes, first try | Customising is cosmetic only. The manager's name is unique, plain characters only, and renaming it costs premium currency; the airline's name and logo (small image, size and format limits) and a description can be changed; offensive text is punished. |
| `841` ("adapt my services") | yes, first try | Services are grouped into a few passenger and cargo categories; each service has a neutral default and side options that specialise the airline, shift characteristics up or down, and may need research first. |

Nothing failed, so no retry was needed. Already known from earlier reading
(`feature-inventory.md`): the seven-day average drives stars and ranking; characteristics use
0–1000 scales and give bonuses; the ranking refreshes at midnight.

## Our design choices

- **Structural profit (our version).** Phase 7's `DailyResult.profit` (flight revenue minus
  running costs of one game day) is our structural profit. We have no payroll, rent, loans,
  alliance tax or income tax yet; when they arrive, their daily share is subtracted in the same
  place. One-off investments (hubs, routes, aircraft, audits, simulations) are **not** part of it.
- **Seven-day average** = sum of the structural profit of the last **7 complete game days**
  divided by 7. A game day with no result (no route flown) counts as 0. Derived on read from the
  stored days; never ticked.
- **Stars** (our thresholds, in config): level = the highest level whose threshold is at most the
  seven-day average. Defaults: 1 at 5,000, 2 at 20,000, 3 at 50,000, 4 at 100,000, 5 at 200,000,
  6 at 400,000, 7 at 750,000, 8 at 1,250,000, 9 at 2,000,000, 10 at 3,000,000 CASH per day.
  Recomputed when a game day's result arrives; stars go down as well as up (no hysteresis in 8).
  Tiers (our names): levels 1–3 **Regional**, 4–6 **Continental**, 7–10 **Global**.
- **Ranking**: once per **game midnight** a job takes every player with at least one stored day,
  sorts by seven-day average (ties: higher airline value, then earlier registration) and stores
  the snapshot. At speed 60 that is every 24 real minutes.
- **Airline value** (our version, derived): cash + purchase price of every aircraft in service +
  price paid for every active hub. Depreciation and resale value come with selling (6b).
- **Characteristics** (our names and scales): `COMFORT`, `RELIABILITY`, `SAFETY`,
  `VALUE_FOR_MONEY`, `ONBOARD_EXPERIENCE`, `EXTRAS` on 0..1000 (start 0), and
  `COST_DISCIPLINE` on −500..+500 (start 0). In phase 8 the only source is objective rewards;
  services and research add to them later (phase 10). Bonuses (our numbers, in config, applied by
  Operations): `VALUE_FOR_MONEY` raises economy demand on routes under 3,000 km by up to +8 % at
  1000; `ONBOARD_EXPERIENCE` raises demand on routes over 6,000 km by up to +8 %; `COMFORT` raises
  business and first demand by up to +10 %; `COST_DISCIPLINE` changes per-flight costs by −5 % at
  +500 to +5 % at −500. The other characteristics are stored and shown; their bonus waits for the
  systems they belong to (punctuality needs the 6b calendar, safety needs incidents). No cargo.
- **Agenda** (our objectives, seeded reference data, about 30 to start): a **starter chain** of 8
  objectives in a fixed order (first hub, first audit, first route, first aircraft, first
  assignment, first profitable game day, first star, second hub), then an **open list** of
  development objectives that are all visible at once (route counts, total route km, fleet size,
  star levels, seven profitable days in a row, a hub on every continent). No deadlines.
  Progress is derived from events the player's contexts already publish. A completed objective is
  **claimed** by the player; the reward is paid then. Rewards: CASH, RESEARCH_POINTS, CREDITS
  (small amounts) and characteristic points. Our numbers.
- **Airline identity**: the Airline belongs to **Player** (ADR 0002 already says so). A player
  names the airline once for free; renaming costs CREDITS through the wallet saga (our price, in
  config). Airline names are unique (case-insensitive, advisory lock), 3 to 40 plain characters.
  A description of at most 300 characters. The logo is an `https` URL like the avatar (no upload
  service yet). The player's display name stays the manager's name.
- **Public profile**: other players can see an airline's name, description, logo, manager name,
  stars and tier, ranking position, characteristics, network (routes and hubs), counts of routes,
  hubs and aircraft, airline value and creation date. **Not** shown: cash balance and last login
  (our choice: less to leak, nothing gameplay needs).

## Bounded contexts and ownership

| Concept | Owner | Why |
|---|---|---|
| Daily structural profit (one game day) | **Operations** (phase 7) | It is the daily result. Progression keeps a replica of the number only. |
| Stars, tier, seven-day average | **Progression** (new, `progression-service`) | Standing is about comparing results over time and across players; Operations settles money and should not also judge players. |
| Ranking snapshot | **Progression** | Needs every player's average at once; one owner, one midnight job. |
| Characteristics (values) | **Progression** | Fed by objectives now, services and research later; one aggregate per airline keeps the clamps in one place. |
| Characteristic **bonuses** (effect on demand and costs) | **Operations**, from a replica of the values | Bonuses change demand and costs, which Operations owns. Same pattern as fleet's route replica. |
| Agenda, objectives, progress, claims | **Progression** | Objectives read facts from many contexts; a reward is a wallet credit like any other. |
| Airline name, description, logo | **Player** | ADR 0002: the Airline is the player's company. |
| Airline value | **Progression**, derived from replicated facts (wallet balances, aircraft prices, hub prices) | It is only used for ranking and the profile. |
| Home blocks, public profile | **home-view** (projection) | Home reads, never calls. The profile is a second read endpoint of the same projection. |

**Rejected:** *Player owns stars* (the ADR 0002 "planned `PlayerRankChanged`"): Player would have
to consume Operations results and run a ranking over all players, which is not what Player is
for. *Operations owns stars and ranking*: it would grow a second responsibility and the ranking
job would compete with settlement. A new **Progression** context keeps both simple. Player's
stored `rank` column stays as it is (always the starting value) and is no longer the source of
Home's stars; ADR 0019 records that `player.rank` on Home now comes from Progression and drops the
planned `PlayerRankChanged`.

New ubiquitous language (section 3): **Structural profit**, **Seven-day average**, **Stars**,
**Tier**, **Ranking**, **Airline value**, **Characteristic**, **Bonus**, **Agenda**,
**Objective**, **Claim**, **Airline profile**.

## Aggregates (progression-service)

| Aggregate | Id | Holds | Methods |
|---|---|---|---|
| `Standing` | `playerId` | stored daily profits of the last 14 game days (child rows), current stars, tier, last game day applied | `recordDay(gameDay, profit)` (idempotent per game day; an older day than the window is ignored), recompute stars → `StarsChanged` when the level changes |
| `RankingSnapshot` | `gameDay` | position, average, stars, airline value per player (child rows) | built once per game midnight by the job; immutable afterwards |
| `AirlineCharacteristics` | `playerId` | the seven values | `add(characteristic, points)`, clamped to the scale → `CharacteristicsChanged` |
| `Agenda` | `playerId` | objective progress rows (`objectiveId`, counter, status `OPEN / COMPLETED / CLAIMED`), claim request ids | `apply(fact)` (idempotent by `eventId`), `claim(objectiveId)` → `ObjectiveClaimed` + `wallet.CreditRequested` (reason `objective.reward`, deterministic `requestId` from `progression:<playerId>:<objectiveId>`); characteristic points are added in a follow-up transaction from `ObjectiveClaimed` (one aggregate per transaction) |

`Objective` is reference data (seeded by migration): id, chain position or null, kind
(`ROUTES_OPENED`, `HUBS_OPENED`, `AIRCRAFT_IN_SERVICE`, `AIRCRAFT_ASSIGNED`, `AUDITS_COMPLETED`,
`PROFITABLE_DAYS_IN_A_ROW`, `STARS_REACHED`, `CONTINENTS_WITH_HUB`, `TOTAL_ROUTE_KM`), target,
rewards. Pure domain functions with unit tests: star level, tier, seven-day average, ranking
order, characteristic clamps, objective progress per kind.

## What is stored and what is derived from game time

- **Stored:** the daily profit per player and game day (replica), stars and tier, the ranking
  snapshot per game day, characteristic values, objective progress and claims, the replicas
  needed for airline value (cash, aircraft prices, hub prices), and the cached game clock.
- **Derived:** the seven-day average (from the stored days), which game day is "yesterday" (game
  clock, as in settlement), when the ranking job must run (the first complete game day not yet
  ranked; it catches up at most one day, older missing days are skipped), the airline value
  shown at read time.
- No ticking per player. The ranking job runs every `app.progression.ranking-interval` (default
  30 s), takes an advisory lock, and does nothing until a new game midnight has passed.

## Events

New topics, key `playerId`, `eventVersion` 1:

| Event | Topic | Payload |
|---|---|---|
| `progression.StarsChanged` | `progression.standing.events.v1` | `playerId`, `stars`, `previousStars`, `tier`, `gameDay`, `sevenDayAverage` |
| `progression.RankChanged` | `progression.standing.events.v1` | `playerId`, `gameDay`, `position`, `players` (only for players whose position changed) |
| `progression.CharacteristicsChanged` | `progression.characteristics.events.v1` | `playerId`, `values` (name → int, every characteristic present) |
| `progression.ObjectiveCompleted` | `progression.agenda.events.v1` | `playerId`, `objectiveId`, `openToClaim` (count after this event) |
| `progression.ObjectiveClaimed` | `progression.agenda.events.v1` | `playerId`, `objectiveId`, `rewards`, `requestId`, `openToClaim` |
| `player.AirlineNamed` | `player.player.events.v1` | `playerId`, `airlineName`, `description`, `logoUrl` (full new identity each time) |

Upstream changes (all additive, v1 stays):

- **Operations** (phase 7): `DailyResultSettled` and `DailyResultUnpaid` both carry `gameDay` and
  `profit` (the unpaid event lacks `profit` in the phase 7 brief: add it there, or here as an
  additive field). Progression needs the profit of every day, paid or not.
- **Wallet**: nothing new; reason `objective.reward` and `airline.rename`.
- **Consumed by Progression** (group `progression-service`): `operations.result.events.v1`,
  `network.route.events.v1`, `network.hub.events.v1`, `fleet.aircraft.events.v1`,
  `wallet.wallet.events.v1` (balances for airline value, and answers to its own credits),
  `world.world.events.v1` (game clock), its own `progression.agenda.events.v1` (characteristic
  points from claims). Network audits publish no event today; `AUDITS_COMPLETED` objectives wait
  until the phase 7 operations audit publishes one (additive `operations.MarketStudyCompleted`).

## Home and profile

- `player.rank` on `GET /api/home/me` is fed by `progression.StarsChanged` (shape unchanged).
- `airline` (already in v1, `null` until now) becomes `{ "name", "hubIata" }` from
  `player.AirlineNamed` and the first `network.HubOpened`; it stays `null` until the airline is
  named.
- `badges.tasks` = objectives completed and not yet claimed (`openToClaim`).
- Additive `"standing": { "stars", "tier", "position", "players", "sevenDayAverage", "gameDay" }`,
  `null` until the first `StarsChanged` or `RankChanged`.
- New `GET /api/home/airlines/{playerId}`: the public profile (fields above), built from the
  rows home-view already projects for every player plus the new ones. It never returns cash. It
  is the only home-view endpoint with a player id in the path; it shows public fields only.

## Progression HTTP API

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/progression/standing` | own stars, tier, average, the 7 days behind it, thresholds of the next level |
| `GET` | `/api/progression/ranking?tier=&page=` | the last snapshot, 50 per page, own position always included |
| `GET` | `/api/progression/characteristics` | own values and the bonus each gives now |
| `GET` | `/api/progression/agenda` | starter chain and open list with progress and rewards |
| `POST` | `/api/progression/agenda/{objectiveId}/claim` | `202`; errors `progression.objective_not_completed` (409), `progression.objective_already_claimed` (409), `progression.objective_not_found` (404) |

Player API (ADR 0019): `PUT /api/players/me/airline { name, description, logoUrl }`: `200` for
the first naming and for description or logo changes; a name change after the first is `202`
(paid in CREDITS, polled like other sagas). Errors `player.airline_name_taken` (409),
`player.invalid_airline_name` (400).

## Tests expected

Domain: star levels at each threshold (just under, exact), stars going down, average with
missing days, ranking ties, clamps at 0, 1000, −500 and +500, each objective kind, claim twice.
Application with fakes: a week of results → stars; a day replayed → no change; midnight job runs
once per game day and catches up one day only; claim → wallet credit with a deterministic
request id, a duplicate wallet answer is ignored; characteristic points from a claim. Web-slice,
listener and ArchUnit tests. Testcontainers tests are written but run by GitHub Actions. The
`e2e` smoke script gains a step: name the airline and see it on Home; claim the "first hub"
objective and see the reward in the wallet.

## Building it with three agents in parallel

Freeze before anyone starts: the event payloads above, the Home `standing` block and the profile
response, the progression and player HTTP API, the wallet reasons.

| Agent | Branch | Owns |
|---|---|---|
| **1: progression-service** | `feat/progression-service` | ADR 0018 and the new service (section 12 checklist: compose, gateway route `/api/progression/**`, CI image row): `Standing`, `RankingSnapshot`, `AirlineCharacteristics`, `Agenda`, objective seed data, ranking job, claim saga, airline value replicas, API |
| **2: player airline + Operations bonuses + home-view** | `feat/progression-upstream` | ADR 0019: Player `Airline` (name, description, logo, rename saga, `AirlineNamed`); Operations additive `profit` on `DailyResultUnpaid`, characteristics replica and bonuses; home-view `standing`, `airline`, `badges.tasks` and the public profile endpoint |
| **3: frontend** | `feat/progression-ui` | ADR 0020: stars and tier on Home, a ranking page, the agenda (starter chain first, claim buttons, reward toasts), characteristics with their bonuses, the airline settings form and public profile pages; mock APIs in Vitest |

Expected conflicts: `ARCHITECTURE.md`, `docker-compose.yml`, gateway routes, `ci.yml`,
`paths.ts`, `ActionDock`. Merge 1 → 2 → 3, then the contract check field by field.

## Out of scope for phase 8

Services and research as characteristic sources (phase 10), cargo characteristics, staff and
payroll, loans, rent and taxes in the structural profit, the Finder map unlock by stars, premium
currency purchases, logo upload, alliances, rewards for the whole agenda, seasonal objectives.
