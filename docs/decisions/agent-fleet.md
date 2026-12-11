# Decision log: Agent 1 (fleet-service, branch `feat/fleet-service`)

The project owner pre-approved every option marked "(Recommended)" for design and scope
questions. Each decision below lists the question, the options, what was chosen and why. The
binding design is [ADR 0011](../adr/0011-fleet-context.md).

| # | Question | Options | Chosen | Why |
|---|---|---|---|---|
| 1 | Game clock? | (a) **Consume `world.GameWorldStarted`, cache epoch/speed/start in a one-row `game_clock` table like home-view (Recommended)**; (b) synchronous call to world | (a) | No sync dependency; ADR 0005 pattern. |
| 2 | Seed prices? | (a) **Our own numbers; cheapest model ≤ 1,500,000 CASH and fits a short route between two large airports (Recommended)** | (a) | KS-40 at 1,200,000, category 3, range 1,600 km. A new player can open LHR–CDG (~85,000) and still buy it. |
| 3 | Wear rates, take-off limit, check threshold? | (a) **Brief's values (80 %, > 10 %), our own rates per band (Recommended)** | (a) | 0.10 / 0.12 / 0.15 / 0.20 / 0.25 % per flown hour for bands 1..5; written in the ADR. |
| 4 | Check while a payment is pending? | (a) **One pending money request per aircraft; a second gets `fleet.payment_pending` (Recommended)** | (a) | Simplest correct rule; guarded under the row lock plus a partial unique index. |
| 5 | Reassigning? | (a) **`AircraftUnassigned(player)` then `AircraftAssigned` (Recommended)** | (a) | Frozen contract. Same route + same rotations is a no-op; same route + other rotations is a reassign. |
| 6 | Runway categories need the caller's JWT, but the replica is built in a Kafka listener (no token). | (a) **Resolve lazily inside the player's request that needs them, outside any transaction, cache in memory and store on the replica row (Recommended)**; (b) a service token (new ADR); (c) call world without a token | (a) | No service-token mechanism exists (ADR 0008 consequence). Recorded as brief difference 1. |
| 7 | Where do late payments of a timed-out *check* go? | (a) **Keep every money request as a child entity of the aircraft; a late debit of an expired request is refunded once (Recommended)**; (b) store only the current pending request id (late check debits are lost) | (a) | The player must never pay for nothing. |
| 8 | How to store wear? | (a) **Real instants + cached clock speed, wear computed at read time (Recommended)**; (b) store game instants (needs the clock at write time, e.g. in the wallet listener) | (a) | Writes never depend on the clock being known; equal to game time while the speed is constant (ADR 0005). |
| 9 | How does an aircraft lose its assignment at 80 %? | (a) **A periodic worn-out job, one aircraft per transaction (Recommended)**; (b) only refuse new assignments | (a) | The brief says it "cannot keep its assignment"; that needs an event, so something must run. The job enforces the limit; wear itself stays derived. |
| 10 | Cabin change while assigned: which error? | (a) **New code `fleet.aircraft_assigned` 409 (Recommended)**; (b) reuse `fleet.invalid_cabin` | (a) | Additive; the frozen list has no fitting code. Flagged in the final report for Agent 3. |
| 11 | `GET /models?routeId=` with an unknown, closed or foreign route? | (a) **`409 fleet.route_not_active` (Recommended)**; (b) ignore the route (fits null) | (a) | Reuses a frozen code; the client asked about a route it cannot use. |
| 12 | world-service down or without `runwayCategory`? | (a) **`503 fleet.airports_unavailable` (Recommended)** | (a) | Same as network's `network.airports_unavailable`. Additive code. |
| 13 | Round-trip rounding? | (a) **Whole game minutes, each leg rounded up (Recommended)** | (a) | Integer maths; never lets an aircraft fly more than 168 h. |
| 14 | Kafka listeners and consumer group | (a) **Three listeners with `idIsGroup = false`, all in group `fleet-service` (Recommended)** | (a) | `@KafkaListener(id=…)` alone would make the id the group id. |
| 15 | Root `build.gradle.kts` (not in the owned-file list) | (a) **Add fleet-service to `serviceModules` (Recommended)** | (a) | Without it the module gets no Boot plugin and the build fails (same as network decision 16). Flagged for the merge. |
| 16 | Integration test clock and jobs | (a) **`@Primary` offset `Clock`, schedules off, jobs run by hand (Recommended)** | (a) | Deterministic, as network-service. |
| 17 | Who declares `wallet.wallet.commands.v1` in dev? | (a) **fleet-service declares it too (same settings) (Recommended)** | (a) | Same reason as network decision 18. |
| 18 | Malformed ids in URLs, body or query | (a) **Malformed aircraft id → `404 fleet.aircraft_not_found`; malformed model id → `404 fleet.model_not_found`; malformed route id → `409 fleet.route_not_active` (Recommended)** | (a) | A malformed id cannot name anything: same answer as an unknown one (network does the same for routes). |
| 19 | Missing body fields, `weeklyRotations < 1`, check type other than `A`/`D` | (a) **`400 request.invalid` via bean validation (Recommended)** | (a) | Same code network uses; added to the contract questions. |
| 20 | Unlocked aircraft reads outside a transaction (assign checks the aircraft before resolving the route) | (a) **Fetch the money requests with an entity graph on unlocked reads (Recommended)**; (b) open-in-view | (a) | Found by the integration test (`LazyInitializationException`); open-in-view stays off. |
| 21 | Concurrency test | (a) **Parallel check requests for one in-service aircraft: at most one `202`, the rest `409`, exactly one `PENDING` row (Recommended)** | (a) | A purchase always creates a new aircraft, so "two pending for one aircraft" can only happen with checks; the pending partial unique index is the backstop. |
| 22 | ARCHITECTURE.md section 9 lists schemas per service (network is missing there too) | (a) **Leave section 9 alone (brief limits edits to the Fleet rows) and flag it for Agent 4 (Recommended)** | (a) | Stays inside the edit scope. |
| 23 | Docker Desktop had stopped during the session | (a) **Start Docker Desktop locally and run the integration test (Recommended)** | (a) | Local, reversible; needed for the definition of done. |
