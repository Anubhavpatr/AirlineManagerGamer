# Decisions log: CI repair agent, pass 2 (branch `fix/ci-green-2`)

Starting point: run #19 (commit 723664c, run id 49479298124), the newest run. Logs, test reports and compose logs are
in `C:\Projects\ci-logs\run19-*`. Docker, compose and Testcontainers were not run on this machine.

## Report

### Integration tests (Testcontainers), job 152319742390

All modules ran. 10 tests failed, in 7 classes of 4 modules (fleet 2, home-view 4, operations 3, staff 1). Every other
class passed, so every service with a database now starts on a real Postgres and Kafka. Banking, network, progression
and research passed completely. There was no hang, container problem or timeout: the longest class took 39 s.

| Cause | Tests | Evidence (log line) | Fix | Expected to pass next run |
|---|---|---|---|---|
| **Application bug.** Home lost the earlier days of `lastSevenDays` and the ranking `positions` at every new event. The rows were bulk-deleted while still loaded in the session, so saving them again inserted nothing | `HomeViewOperationsIntegrationTest` (3) | `Expected size: 2 but was: 1`; `Expected size: 1 but was: 0`; `could not find the following elements: ["2066-09-10", "2066-09-11"]` | 39727a8 | Very likely. Checked in a temporary H2 test: 1 of 3 days kept before, 3 of 3 after |
| **Application bug, below 1 µs.** `AircraftDeliveryScheduled` carried nanoseconds, the stored delivery time microseconds | `FleetDeliveryAndSaleIntegrationTest` (1) | `expected: ...30.917137Z but was: ...30.917136507Z` | b024d49, with a unit test | Very likely |
| **Test wrong.** "The new tables start empty" ran after tests of the same class that insert rows | `AircraftOrderMigrationTest`, `HomeOperationsMigrationTest`, `ServiceSettingsMigrationTest`, `TrainingMigrationTest` (1 each) | `expected: 0L but was: 1L` (also 2L, 3L) | f724c1c: that test runs first | Very likely |
| **Test wrong.** Expected values from round 7; since round 9 (ADR 0031) the market view includes the + 5 % reliability bonus | `ReplicasAndMarketsIntegrationTest` (2) | `expected: 857L but was: 900L`; `expected: 214L but was: 225L` | 21d2139: 6,000 x 1.05 / 7 = 900 and 1,500 x 1.05 / 7 = 225 | Very likely |

Chance that the job turns green: high. What could still fail behind it: an assertion after the one that stopped each of
the 10 tests. I read those and found no mismatch.

### End-to-end smoke (docker compose), job 152319742221

| Cause | Evidence (log line) | Fix |
|---|---|---|
| The images were never built, so no service started and no smoke step ran. 13 parallel image builds each downloaded Gradle and all dependencies, and Maven Central refused them | `Could not GET 'https://repo.maven.apache.org/maven2/...'. Received status code 429 from server: Too Many Requests` | 173a341: the builds share one Gradle cache and use it one at a time; CI tries the build up to 3 times, continuing from that cache |

Chance that the build step passes: high, but the Dockerfile change is untested because Docker was not run here.
Chance that the whole job turns green: moderate, because the smoke steps from Home onwards have not run since the
services were repaired. The image build may take longer than run 18's 7 minutes, as the builds now take turns; the job
limit of 46 minutes is unchanged.

### Static cross-check

- Run 19 already proves on a real Postgres, for every service: the migrations, the entity mapping (`ddl-auto: validate`)
  and the start-up of the Spring context.
- Compose environment, the 13 health ports (8080 to 8092), gateway routes, topic declarations and listeners match.
- Smoke numbers compared with the ADRs and the configuration: hiring 300, training 400 / 900 / 2,500, manager saving
  9 x 6 = 54, order discount 300 bp with cap 600, rating BB at 25 with capacity 500,000, 200,000 R$ a day. No mismatch.
- No other bulk delete followed by a save exists in the services.

### What CI must still prove

- The 10 repaired tests.
- The image build with the shared cache.
- Home-view, progression, staff and fleet start in compose, and 12 services plus Postgres and Kafka fit in the runner.
- Every smoke step from `Home shows the player, the wallet and no hubs yet` to the market loan's judgement.

### Can round 13 start?

Yes, from this branch once it is merged. No known cause is left open. If the next run is red only in later smoke steps,
round 13 can continue beside that repair. Round 13 must add port 8093 to the health wait in `ci.yml` and copy a current
Dockerfile for cargo-service.

## Decisions

| # | Question | Chosen | Why |
|---|---|---|---|
| 1 | Home strip | Clear the session in the two bulk deletes | Smallest change; the adapters stay as they are |
| 2 | Regression test for 1 | None added | The three integration tests cover it. The temporary H2 test was removed: H2 is not a project dependency |
| 3 | Delivery time | Truncate in the domain, not in the test | Event and API must show the same time; `Aircraft` already truncates for reassignments |
| 4 | Migration tests | Run the emptiness test first (`@Order(1)`) | Every assertion is kept; a separate database per test is slower |
| 5 | Demand tests | Change the two expected numbers | The code follows ADR 0031; the tests are older than it |
| 6 | HTTP 429 | Shared locked Gradle cache in the Dockerfiles plus a retry | Removes the repeated downloads, also for local builds; a retry alone would repeat them |
| 7 | Timeouts | Unchanged | Integration took 13 of 60 minutes |
| 8 | Containers shared per test JVM | Not done | Not needed at this run time |
| 9 | `pactConsumerTests`, npm | Not run | No pact, client, payload or frontend code changed |

Local check after the fixes: `./gradlew build -x integrationTest --continue` passed for all modules.
