# Agent localdev decision log

Task: run every Spring service on the host (Gradle `bootRun`, profile `local`) with only
PostgreSQL and Kafka in Docker. Branch `feature/local-dev-compose`. Standing rule: no questions
to the user; every open point is decided here, taking the recommended option. Docker, Gradle
and npm were not run (the user runs them).

| # | Question | Options | Chosen | Why |
|---|---|---|---|---|
| 1 | Does anything outside the services create schemas or topics that the small compose file must mirror? | (a) **add nothing: schemas come from each service's Flyway (`spring.flyway.schemas`, auth uses `public`), topics from each service's `NewTopic` beans (`KafkaTopicConfig`); `docker-compose.yml` has no init scripts and no topic container (Recommended)**; (b) add an init container anyway | (a) | Read `docker-compose.yml` (no `docker-entrypoint-initdb.d` mount, no extra container) and the services' `application.yml` / `KafkaTopicConfig`. Auto-create stays `false`, as in the full stack. |
| 2 | Kafka listeners in `docker-compose-small.yml` | (a) **copy all three (PLAINTEXT, DOCKER, CONTROLLER) unchanged (Recommended)**; (b) drop the DOCKER listener because no container client exists | (a) | DOCKER is also the inter-broker listener (`KAFKA_INTER_BROKER_LISTENER_NAME`); the brief asks for a faithful copy. Host processes use PLAINTEXT://localhost:9092. |
| 3 | Compose variable defaults | (a) **`${VAR:-default}` with the `.env.example` values, also inside the Postgres healthcheck (Recommended)** | (a) | Works without `.env`. |
| 4 | Running both stacks at the same time | (a) **not supported: same host ports 5433 and 9092; separate project name and volumes so neither touches the other's data (Recommended)**; (b) other ports for the small stack | (a) | Other ports would break every `application-local.yml` default. Documented in the compose header and README. |
| 5 | `AUTH_DB_URL` schema | (a) **no `currentSchema` (schema `public`), exactly as auth's `application-local.yml` (Recommended)**; (b) `currentSchema=auth` as in the brief's example | (a) | The brief says to use each service's real schema; auth has no own schema (README "Database": `public` (auth)). `currentSchema=auth` would point at a schema that does not exist. |
| 6 | How `application-local.yml` reads the URL | (a) **`url: ${<SVC>_DB_URL:<previous value>}` with the previous value (including `${POSTGRES_DB:airline_manager}`) as nested default (Recommended)** | (a) | Spring resolves nested placeholders in defaults, so the resolved URL is identical when the variable is unset. Only the `url:` line of the seven files changed (checked with `git diff`). |
| 7 | Gateway service URLs | (a) **`APP_ROUTES_<NAME>SERVICEURL` variables in `.env`; the gateway binds `app.routes` with `@ConfigurationProperties` (`GatewayProperties`), and environment variables outrank `application-local.yml`; no gateway file changed (Recommended)**; (b) edit the gateway's `application-local.yml` | (a) | The brief allows only the datasource URL change under `services/`. The values equal the current ones. |
| 8 | `SPRING_PROFILES_ACTIVE`, `KAFKA_BOOTSTRAP_SERVERS` in `.env.example` (also copied for the full stack) | (a) **add them; harmless for `docker-compose.yml`, whose services set their own `environment:` values and use no `env_file` (Recommended)** | (a) | Compose uses `.env` only for interpolation. |
| 9 | `.env` | (a) **create it as a copy of the new `.env.example` (same secrets, nothing changed); it is ignored by `.gitignore` line `.env` (checked with `git check-ignore`) and never added (Recommended)** | (a) | |
| 10 | Line endings of `.env.example` | (a) **CRLF in the working copy like the existing lines (git stores LF, `core.autocrlf=true`) (Recommended)** | (a) | The first append mixed LF into a CRLF file; normalized before committing. |
| 11 | How a service is launched | (a) **`cmd.exe /c gradlew.bat --no-daemon --console=plain :services:<p>:bootRun > logs\local\<p>.log 2>&1` via `Start-Process -WindowStyle Hidden -PassThru`, working directory the repo root, relative paths (Recommended)**; (b) PowerShell redirection of `gradlew.bat` | (a) | In 5.1, `2>&1` on a native command wraps stderr in error records (and throws under `ErrorActionPreference Stop`); `Start-Process` cannot send stdout and stderr to one file. Relative paths avoid quoting problems if the repo path has spaces. |
| 12 | Gradle daemon | (a) **`--no-daemon` for every Gradle call from the scripts (Recommended)**; (b) daemons | (a) | Eight parallel invocations would leave up to eight idle daemons (hours, ~512 MB each) after `stop-all`, and with a daemon the Spring JVM is a child of the daemon, not of the launcher. Cost: some seconds more per start. |
| 13 | Parallel builds of shared libs | (a) **one upfront `bootJar` build of the selected services (`logs\local\build.log`), then the `bootRun`s find everything up to date; `-SkipBuild` to skip it (Recommended)**; (b) let each `bootRun` compile | (a) | Concurrent Gradle builds of the same project can write the same `libs/*/build` outputs at once. `bootJar` depends on the same runtime classpath (lib jars + classes) as `bootRun`, so no lib list is needed in the script. |
| 14 | "World first, then the others after it answers" | (a) **every service has actuator and permits `/actuator/health/**` without a token, so wait for HTTP 200 on `:8085/actuator/health` (up to `-TimeoutSeconds`, default 300), warn and continue on timeout; then start the rest, the gateway last, and wait for all (Recommended)** | (a) | Checked `build.gradle.kts` (actuator in every service) and each `SecurityConfig`. CI already polls `/actuator/health` on the gateway. |
| 15 | What `pids.txt` records | (a) **per service the launcher (`cmd.exe`) and, once healthy, the process listening on its port (the Spring JVM), with pid, port and start time, tab-separated (Recommended)**; (b) launcher only | (a) | If the JVM is not inside the launcher's tree, killing the launcher tree alone would leave it running. Recording it keeps "kill only what is in pids.txt" true. |
| 16 | PID reuse | (a) **`stop-all` kills a pid only if the running process has the recorded start time; otherwise it warns (Recommended)** | (a) | "Never kills anything else", also after a reboot. |
| 17 | A service port still listening after `stop-all` (e.g. a service that never became healthy, so its JVM pid was not recorded) | (a) **report the owning pid and the taskkill command, kill nothing (Recommended)** | (a) | Standing rule. |
| 18 | `start-all` when a recorded process still runs / a port is taken | (a) **refuse to start while `pids.txt` has a live process; skip a service whose port is in use, with a warning (Recommended)** | (a) | Avoids orphaned processes and clashes with the full stack. |
| 19 | `-Only` names | (a) **short (`auth`) or full (`auth-service`), comma-separated or array, case-insensitive; unknown names fail with the known list (Recommended)** | (a) | `powershell -File` passes `a,b` as one string. |
| 20 | `.env` parsing | (a) **no inline comments: everything after the first `=` is the value (trimmed, one pair of matching quotes removed); lines without `KEY=` are skipped with a warning; values are never printed (Recommended)** | (a) | Values (URLs, secrets) may contain `#`. |
| 21 | Logs folder | (a) **add `logs/` to `.gitignore` (`*.log` was already ignored, `pids.txt` was not) (Recommended)** | (a) | |
| 22 | Profile for `bootRun` | (a) **from `SPRING_PROFILES_ACTIVE=local` in `.env` (inherited by the launched processes), no `--args` (Recommended)** | (a) | No quoting of `--args` through `cmd.exe`. |
| 23 | README | (a) **new section after "Fast local iteration", which stays as is; Layout lists the new file and folder (Recommended)** | (a) | Do not remove existing content. |

## Verification (by reading, no Docker, Gradle or npm)

- Compose: compared `docker-compose-small.yml` line by line with the `postgres` and `kafka`
  services of `docker-compose.yml` (image, env, ports, healthchecks, auto-create off).
- YAML: the seven `application-local.yml` diffs change only the `url:` line, same indentation.
- PowerShell: each script parsed with Windows PowerShell 5.1's own parser
  (`[System.Management.Automation.Language.Parser]::ParseFile`, 0 errors) and checked for
  non-ASCII bytes (none); no `&&`, `??` or `?.`.
- `load-env.ps1` was dot-sourced in throwaway `powershell.exe` processes (it only sets
  variables): against a scratch `.env` with quotes, `#`, extra `=`, blank lines and a bad line,
  with no `.env` (clear error), and against the real `.env` (23 variables, profile `local`).
- `-Only` normalization tested on sample inputs.
- Names: Gradle projects from `settings.gradle.kts`, ports from each `application.yml`, schemas
  from each `application.yml` / `application-local.yml`.
