# Demo on Railway

Runs the whole game for a short demo (about 15 minutes) from the images that CI pushes to ghcr.io, then removes
everything. Nothing here is meant for production: the data is lost when Postgres stops.

| File | Purpose |
|---|---|
| `deploy.ps1` | Creates or restarts everything and prints the public address |
| `teardown.ps1` | Deletes deployments, volumes, services and the project |
| `stop-and-wipe.ps1` | Stops the demo and removes its data, keeps project and services |
| `vars/<service>.env` | Every variable of that service |

## Before the demo

1. **Plan: Hobby** ($5 a month, includes $5 of usage). The trial is too small for 17 services. Memory costs
   $10 per GB per month and CPU $20 per vCPU per month, so 15 minutes of about 7 GB cost a few cents.
2. **Images.** A push to `main` must have finished with every `Image ...` job green. This branch must be in it:
   older frontend images have a fixed gateway address and cannot start on Railway.
   - Every package must be **public**: GitHub > profile > Packages > `airline-manager-<service>` >
     Package settings > Change visibility.
   - `denied: permission_denied: write_package` in a job: same page, Manage Actions access > Add repository >
     role **Write**, then "Re-run failed jobs". This is a setting, not code.
3. **Railway CLI** (the scripts were written for 5.88):

   ```powershell
   npm install -g @railway/cli
   railway login
   ```

4. Check without creating anything. It reports private, missing or mixed images:

   ```powershell
   cd scripts\railway
   powershell -ExecutionPolicy Bypass -File .\deploy.ps1 -DryRun
   ```

## Deploy

```powershell
powershell -ExecutionPolicy Bypass -File .\deploy.ps1
```

Start it well before the demo; the first start has not been timed yet. Order: Postgres and Kafka, world and auth, the
other services, gateway, frontend. Each group starts when the one before has logged that it is ready. Only the
frontend gets a public domain. Two accounts or workspaces: add `-Workspace <name>`.

After an error, run it again: it keeps what runs, updates the variables and starts what is missing.
`-Redeploy` restarts everything, for a new image or changed variables. `-Tag sha-<commit>` picks one build.

Passwords are generated once into `.secrets.local.json` (git-ignored). The `CHANGE_ME_...` values in `vars/` are
placeholders that the script fills in.

## After the demo

- [ ] `powershell -ExecutionPolicy Bypass -File .\teardown.ps1` (type the project name, then confirm the CLI's question)
- [ ] The last line is `NOTHING LEFT`. Otherwise run it again, or follow the dashboard path it prints.
- [ ] Dashboard > Workspace settings > Usage: nothing is still running. Or `railway usage projects`.
- [ ] If you do not need the plan any more, cancel Hobby: it is a monthly subscription.

To continue later with the same project, run `stop-and-wipe.ps1` instead. It asks you to type `WIPE`, stops all
services and deletes every volume; `deploy.ps1` starts them again with an empty database. With `-DatabaseOnly` it keeps
a Postgres volume and drops the 12 schemas and the auth tables through `psql`. That needs psql on this computer and a
public address for Postgres (`railway tcp-proxy create --port 5432 --service postgres`).

### Storage

The scripts create **no volume**. Postgres is the plain `postgres:16-alpine` image, because Railway's Postgres template
always comes with a volume. Kafka needs none either: the services create their topics when they start.

If somebody adds a volume, it is billed at **$0.15 per GB per month until it is deleted**, also when nothing runs. Both
scripts delete volumes, Postgres first. Railway then queues a volume and removes it within 48 hours; as long as it
lists such a volume, `teardown.ps1` reports it and exits with 1 instead of printing `NOTHING LEFT`.

## Good to know

- **Names are addresses.** A service is reachable as `<service name>.railway.internal` inside its environment, so do not
  rename services. `${{postgres.PGHOST}}` refers to a variable of the service named `postgres`.
- **New environment.** Environments created since 16 October 2025 resolve private names to IPv4 and IPv6; older
  ones only to IPv6. `deploy.ps1` creates a new project and therefore a new environment.
- **Do not restart Postgres alone.** Its data is gone afterwards and the running services miss their tables. Run
  `deploy.ps1`, or `deploy.ps1 -Redeploy`, which restart the services too.
- **Demo speed** equals the CI e2e job: a game day takes 30 s (`WORLD_SPEED=2880`), an aircraft arrives after 8 s,
  research is 300 times faster. `WORLD_SPEED` is read only when the world is first started.
- **Logs:** `railway logs --service fleet-service --lines 200`.

## Variable names

Names that differ from `.env.example` or from what one might expect:

| Not this | But this | Why |
|---|---|---|
| `FLEET_DELIVERY_LIGHT`, `_MEDIUM`, `_HEAVY` | `APP_FLEET_DELIVERY_LIGHT`, ... | The short names exist only in `docker-compose.yml`, which translates them |
| `FLEET_DELIVERY_CHECK_INTERVAL` | `APP_FLEET_DELIVERYCHECKINTERVAL` | same |
| `FLEET_ORDER_FULFILMENT_INTERVAL` | `APP_FLEET_ORDERFULFILMENTINTERVAL` | same |
| `OPERATIONS_SETTLEMENT_INTERVAL` | `APP_OPERATIONS_SETTLEMENTINTERVAL` | same |
| `PROGRESSION_RANKING_INTERVAL` | `APP_PROGRESSION_RANKINGINTERVAL` | same |
| `STAFF_PAYROLL_INTERVAL` | `APP_STAFF_PAYROLLINTERVAL` | same |
| `CARGO_SETTLEMENT_INTERVAL` | `APP_CARGO_SETTLEMENTINTERVAL` | same |
| `AUTH_DB_URL` with `?currentSchema=auth` | `AUTH_DB_URL` without a schema | Auth uses schema `public` |

`WORLD_SPEED`, `WORLD_SERVICE_URL` and `RESEARCH_DURATION_DIVISOR` are read by the services under these names. The ports
are not in alphabetical order: progression is 8089, research 8090, banking 8091.

## By hand in the dashboard

Only needed when the CLI fails.

- **Service from an image:** New project > Deploy a Docker image. Name it exactly as its file in `vars/`, then
  Variables > Raw Editor: paste the file and replace the `CHANGE_ME_...` values (the same ones everywhere).
- **Public address:** `frontend` > Settings > Networking > Generate Domain, port 80.
- **Stop:** service > Deployments > the active one > menu > Remove.
- **Delete a volume:** Project > the volume on the service canvas > Settings > Delete Volume.
- **Delete the project:** Project > Settings > Danger > Delete Project.
