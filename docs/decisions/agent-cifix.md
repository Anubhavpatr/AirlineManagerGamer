# Decisions log: CI repair agent (branch `fix/ci-green`)

Starting point: run #18 (commit 2f11714, run id 49461893470). Backend, frontend and contracts green; integration and
e2e red. Logs are in `C:\Projects\ci-logs\`. No Docker, compose or Testcontainers was run on this machine, so nothing
below has been proven against a real Postgres or Kafka yet.

## Report

### Integration tests (Testcontainers), job 152262597106

| Cause | Evidence | Commit |
|---|---|---|
| Banking, network and operations: the shared abstract support class has a nested `@TestConfiguration`, which Spring Boot only detects on the test class itself | Log, run 18: `No qualifying bean of type 'com.airlinemanager.banking.BankingIntegrationTestSupport$OffsetClock' available`, 9 of 9 banking tests. Same cause for all network tests in runs 48917811129 to 48931468177. Operations is the same code shape and never got its turn. Reproduced and fixed in a temporary test without a database | `fix(ci): import the shared TestBeans ...` |
| Fleet: `v5KeepsExistingRowsAndEnforcesTheNewStates` left `SET search_path` on a pooled connection | Log, runs 48989894553, 49028366810, 49030070800: `ERROR: relation "job_lease" does not exist`. That this test caused it is read from the code | `fix(ci): keep the fleet V5 migration test off ...` |
| Home-view, progression, staff: the context cannot start (same cause as e2e) | e2e log, run 18 | `fix(ci): register the nested Spring Data repositories ...` |
| Staff and progression: `info().applied()` contains a row without a version | Not in a CI log. Checked with Flyway 10.10.0 on H2 | `fix(ci): ignore Flyway's schema-creation row ...` |

Integration was last green in run 48889506793 (commit 2e50c34) and has been red since round 4. Gradle stopped at the
first failing module, so the later modules never ran. CI now uses `--continue`.

### End-to-end smoke (docker compose), job 152262597188

| Cause | Evidence | Commit |
|---|---|---|
| Home-view, progression and staff exit at start-up: their Spring Data repositories are nested in a holder class, which the default scan skips | Log, run 18: `APPLICATION FAILED TO START ... required a bean of type 'HomeStandingSpringDataRepositories$Standings' that could not be found`; also `RankingSpringDataRepositories$Cursors` and `PayrollSpringDataRepositories$Cursors`. The smoke then failed at `Home shows the player, the wallet and no hubs yet` | `fix(ci): register the nested Spring Data repositories ...` |
| Fleet exits: Postgres is out of connections | Log, run 18: `FATAL: sorry, too many clients already` | `fix(ci): allow 200 Postgres connections ...` |

This was a real application bug, not only a CI problem: those three services could not start anywhere.
The three services now start their complete Spring context (checked once, locally, without a database or Kafka).

Local check after the fixes: `./gradlew build -x integrationTest --continue` passed for all modules.

### What CI must still prove

- Operations, staff, progression and research integration tests: they have never run in CI. Banking has run but never
  passed; network has not passed since round 3. I compared them with the migrations and code and found no other mismatch.
- The smoke steps of rounds 8 to 12 (research, loans, ranking, staff, services, orders, training, market loans): no run
  has reached them. Their expected numbers, error codes, ports and gateway routes match the code and configuration.
- Everything that only a real Postgres or Kafka shows: native SQL, `FOR UPDATE SKIP LOCKED`, Kafka timing.
- That 12 services fit in the runner's memory together. No out-of-memory line was seen in run 18, but four
  services were dead in that run.

### Can round 13 start?

Yes. The known integration failures are fixed. Start from this branch once it is merged, and read the next CI run
first: with `--continue` it lists every remaining failure at once.

## Decisions

| # | Question | Chosen | Why |
|---|---|---|---|
| 1 | Detect the shared test beans | `@Import` on the three support classes | One line each; the alternative is copying the configuration into every subclass |
| 2 | Nested repositories | `@EnableJpaRepositories(considerNestedRepositories = true)` in each persistence package, not splitting the holder classes | Smallest change; ArchUnit allows Spring Data only in that package |
| 3 | Guard for 2 | `SpringDataRepositoriesConfigTest` in the three services, without a database | The normal build was green while the services could not start. It fails when the flag is removed (checked for staff) |
| 4 | Tests changed | Fleet V5 test, and the migration-list tests of staff and progression | The tests themselves were wrong; every assertion is kept |
| 5 | Postgres connections | `max_connections=200` in both compose files, not smaller pools | 12 services x 10 = 120 exceeds 100; pool sizes are application behaviour |
| 6 | Wait step in e2e | All 13 health endpoints instead of the gateway's | A dead service now fails at the start and is named |
| 7 | Integration timeout | 40 to 60 minutes | `--continue` runs all modules, several for the first time |
| 8 | Running integration tests against local stand-ins | Not done | The brief reserves them for GitHub |
| 9 | Pact tests | `pactConsumerTests` not run | No pact, client or contract code changed |
