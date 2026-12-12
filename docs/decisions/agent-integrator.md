# Decisions log: Agent 4 (integrator: 5b close, 6a merge, phase 7 research)

The project owner pre-approved every option marked "(Recommended)". Each decision lists the
question, what was chosen, and why.

## Research (fleet brief)

| # | Question | Chosen | Why |
|---|---|---|---|
| R1 | Who owns aircraft models? | Fleet, as read-only reference data seeded by migration (Recommended) | Only Fleet uses them. This mirrors World's airports. |
| R2 | How a runway maps to an aircraft category | World derives `RunwayCategory` 1..10 from `runwayMeters` (300 m steps from 1,000 m). No migration. Additive `runwayCategory` on `AirportResponse`. (Recommended) | The airport is World's data and the category is a pure function of it. Nothing stored means nothing to migrate. |
| R3 | How Fleet learns route distance and category | Local `route_replica` built from `network.route.events.v1`, with categories through the world ACL. No change to network events. (Recommended) | Network stays untouched, so the three fleet agents do not conflict with each other. |
| R4 | Wear accrual | Derived from game time and the rotation count. No ticking job. (Recommended) | Same approach as the Home game clock. No scheduler, no event storm. |
| R5 | Home contract | Additive `fleet` object, amending section 6 through ADR 0011 (Recommended) | The Fleet button needs a count. The field is additive, so v1 stays. |
| R6 | ADR number for fleet | 0011 | 0008–0010 were taken by the 5b agents. |
| R7 | Sources | Both sources were fetched and summarised in our own words. Unread pages are listed in the brief. | As the task required. |
| R8 | Who owns demand, fares and revenue? | A new **Operations** context (`operations-service`, 8088) with `RouteMarket` and `DailyResult`, fed by network and fleet events (Recommended) | If Network owned it, Network would depend on Fleet's supply. If Fleet owned it, Fleet would need a route-level aggregate. A third context keeps both unchanged except for additive fields. |
| R9 | Where airport market size comes from | Stored `market_size` column in World (`V3`), and Network snapshots it onto `RouteOpened` (Recommended) | No existing field predicts traffic. The settlement job has no player token, so the values must arrive on events (the ADR 0011 lesson). |
| R10 | Demand model | A weekly rate per class, linear in fare, peaking revenue at the reference fare. Never stored or ticked (Recommended) | Derived like the game clock and wear, and it makes the "ideal price" exact and testable. |
| R11 | How revenue reaches the wallet | One net request per player per game day: `CreditRequested` `flight.revenue` or `DebitRequested` `flight.loss`. Deterministic `requestId`. An unpaid loss is carried forward (Recommended) | One request per game day, not one per flight. Idempotent on recompute, and the balance never goes negative. |
| R12 | Oversupply penalty | It emerges from the formulas: passengers are shared by seats, and costs are paid per seat flown (Recommended) | No special case to test or explain. The simulation endpoint shows the effect. |
| R13 | How Operations learns the seats on a route | Additive supply fields on `fleet.AircraftAssigned` (Recommended) | The cabin is frozen while assigned (ADR 0011), so no new event type is needed. |
| R14 | Phase 7 split | 1 operations-service / 2 upstream additive changes + home-view / 3 frontend (Recommended) | Same shape as 5b and 6a, and each agent owns separate files. |
| R15 | Sources for phase 7 | LevelWinner and help.airlines-manager.com (3 categories, 12 articles). Nothing failed. The list is in the brief (Recommended) | As the task required. Summarised in our own words, with our own numbers. |

## Integration

### Round 2 (phase 5b: network-service, home routes, network UI), verified on `main` at `c8720d2`

| Check | Result |
|---|---|
| `./gradlew build` | passed: 362 unit, web-slice and ArchUnit tests, 0 failures |
| `./gradlew integrationTest` (Docker 29.1) | passed: 46 Testcontainers tests (outbox 8, auth 3, home-view 11, network 7, player 5, wallet 9, world 3), 0 failures |
| frontend `npm ci && npm test && npm run build` | passed: 17 files, 116 Vitest tests; build 217 kB JS (71 kB gzip) |
| smoke, `docker compose up --build` | 9/9 passed. User 1: wallet 5,000,000; DXB→LHR (5,497 km, cost 599,700) became `ACTIVE`; cash 5,000,000 → 4,400,300 (exactly the cost); Home listed DXB-LHR; `DELETE` → 204, the route left Home and is `CLOSED`. User 2: SYD→LHR (1,752,000) and AKL→LHR (1,886,400) `ACTIVE`, then SYD→JFK (1,651,400) with 1,361,600 cash → `CANCELLED` `wallet.insufficient_funds`, balance unchanged at 1,361,600. |

Nothing was red, so round 2 needed no `fix:` commits. Housekeeping commit `c8720d2`: README
(network-service 8086, `/network`), network brief status → implemented (ADR 0008), roadmap row 6 →
6a in progress.

### Round 3 (phase 6a: fleet-service, world runway category + Home fleet, fleet UI), merged on `main` at `d27ff75`

Merged with `--no-ff` in the order `feat/fleet-service` (`c136ea1`), `feat/fleet-world-home`
(`c6672a1`), `feat/fleet-ui` (`d27ff75`). Two `fix:` commits followed on `main`: `2370bbd`
(fleet publishes `AircraftUnassigned` before `AircraftAssigned` on a reassign) and `2e50c34`
(home-view counts every fleet delta once, without the stale-time guard; ADR 0012).

This section was missing from the log when round 3 closed. It is written afterwards, so it only
claims what can be shown now:

| Check | Result |
|---|---|
| `./gradlew build` on `main` at `2cdc166` (round 3 plus both fixes) | passed, re-run by the integrator on 2026-12-12: 503 unit, web-slice and ArchUnit tests, 0 failures |
| `./gradlew integrationTest` | **not run by the integrator.** The agents' DONE reports say fleet-service passed 7 of 7 and world + home-view passed in their own worktrees; that is their claim, not an integrator check |
| frontend `npm ci && npm test && npm run build` | not recorded for round 3; it is run again on the round 4 merge (below) |
| full-stack smoke with `docker compose up --build` | **not run.** No end-to-end evidence exists for phase 6a; the new GitHub Actions `e2e` job (round 4) is the first automated one |
