# DONE: local dev (services on the host, Postgres and Kafka in Docker)

Branch `feature/local-dev-compose`, not pushed. Decisions: [`agent-localdev.md`](agent-localdev.md).

## Added or changed

- `docker-compose-small.yml`: only `postgres` (16-alpine, 5433) and `kafka` (4.4.0 KRaft, 9092,
  advertised `localhost:9092`), copied from `docker-compose.yml`; project `airline-manager-small`,
  volumes `pg_data_small`, `kafka_data_small`, `${VAR:-default}` values. No init container:
  Flyway creates the schemas and the services' `NewTopic` beans create the topics.
- `.env.example`: new block (profile, Kafka, one `<SVC>_DB_URL` per service, `WORLD_SERVICE_URL`,
  `APP_ROUTES_*` for the gateway). Existing lines kept.
- `.env` (gitignored, not committed): copy of the new `.env.example`.
- Seven `application-local.yml`: `url: ${<SVC>_DB_URL:<previous url>}`; identical when unset.
  Auth stays on schema `public` (no `currentSchema`).
- `scripts/local/`: `load-env.ps1`, `start-all.ps1` (`-Only`, `-NoGateway`, `-SkipBuild`,
  `-TimeoutSeconds`), `stop-all.ps1`, `status.ps1`. Windows PowerShell 5.1, ASCII.
- `.gitignore`: `logs/`.
- `README.md`: section "Run locally (services on the host, Postgres and Kafka in Docker)".
  `docker-compose.yml` unchanged.

## How it was verified

By reading only, plus static checks: scripts parsed with the Windows PowerShell 5.1 parser
(0 errors, ASCII only); `load-env.ps1` dot-sourced in throwaway processes against scratch and
real `.env` files; compose and YAML compared with the originals. No Docker, Gradle or npm run,
so nothing has been started end to end yet.

## Try first

```powershell
docker compose down                                  # if the full stack is running (same ports)
docker compose -f docker-compose-small.yml up -d
.\scripts\local\start-all.ps1                        # first run builds; may take a few minutes
.\scripts\local\status.ps1
cd frontend\web; npm install; npm run dev
```

Open http://localhost:3000, register, choose a hub. Afterwards:

```powershell
.\scripts\local\stop-all.ps1
docker compose -f docker-compose-small.yml down      # add -v to reset all data
```

If a service is not UP, read `logs\local\<service>.log` (and `logs\local\build.log` if the
build failed). If PowerShell blocks the scripts: `Set-ExecutionPolicy -Scope Process Bypass`.
