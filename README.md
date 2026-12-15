# Airline Manager

A browser-based airline management game: Java 21 / Spring Boot microservices (DDD, hexagonal),
PostgreSQL with Flyway, Kafka with a transactional outbox, and a React + TypeScript frontend,
all runnable with Docker Compose.

**Read [`ARCHITECTURE.md`](ARCHITECTURE.md) before changing code.** It defines the bounded
contexts, package layout, messaging rules and the Home screen read model. Decisions are recorded
in [`docs/adr/`](docs/adr/):

| ADR | Decision |
|---|---|
| [0001](docs/adr/0001-pessimistic-locking.md) | Pessimistic locking |
| [0002](docs/adr/0002-player-context.md) | Player context |
| [0003](docs/adr/0003-wallet-context.md) | Wallet context |
| [0004](docs/adr/0004-home-view.md) | Home view |
| [0005](docs/adr/0005-world-context.md) | World context |
| [0006](docs/adr/0006-wallet-credit-debit.md) | Wallet credit and debit |
| [0007](docs/adr/0007-frontend-routing-and-profile.md) | Frontend routing and profile |
| [0008](docs/adr/0008-network-context.md) | Network context |
| [0009](docs/adr/0009-home-routes-projection.md) | Home routes projection |
| [0010](docs/adr/0010-frontend-network.md) | Frontend network |
| [0011](docs/adr/0011-fleet-context.md) | Fleet context |
| [0012](docs/adr/0012-runway-category-and-home-fleet.md) | Runway category and Home fleet |
| [0013](docs/adr/0013-frontend-fleet.md) | Frontend fleet |
| [0014](docs/adr/0014-airport-markets-and-home-hubs.md) | Airport markets and Home hubs |
| [0015](docs/adr/0015-network-hubs-audits-and-pricing.md) | Network hubs, audits and pricing |
| [0016](docs/adr/0016-frontend-hubs-and-airport-browser.md) | Frontend hubs and airport browser |
| [0017](docs/adr/0017-operations-context.md) | Operations context |
| [0018](docs/adr/0018-outbox-relay-mini-transactions.md) | Outbox relay with mini transactions |
| [0019](docs/adr/0019-database-coordination-and-job-leases.md) | Database coordination and job leases (lock inventory) |
| [0020](docs/adr/0020-delivery-delay-and-selling-aircraft.md) | Delivery delay and selling aircraft |
| [0021](docs/adr/0021-weekly-calendar.md) | Weekly calendar |
| [0022](docs/adr/0022-frontend-delivery-sale-calendar.md) | Frontend delivery, sale and calendar |
| [0023](docs/adr/0023-operations-upstream-and-home.md) | Operations upstream and Home |
| [0024](docs/adr/0024-frontend-operations.md) | Frontend operations |
| [0025](docs/adr/0025-wallet-cash-flow.md) | Wallet cash flow |
| [0026](docs/adr/0026-research-context.md) | Research context |
| [0027](docs/adr/0027-banking-context.md) | Banking context |
| [0028](docs/adr/0028-research-upstream-unlocks-and-discounts.md) | Research upstream: aircraft unlocks and study discounts |
| [0029](docs/adr/0029-frontend-research-and-bank.md) | Frontend research and bank |
| [0030](docs/adr/0030-progression-context.md) | Progression context: stars, daily ranking, characteristic points |
| [0031](docs/adr/0031-operations-banking-home-progression-upstream.md) | Loan charges, spending level, characteristics, standing on Home |
| [0032](docs/adr/0032-frontend-progression.md) | Frontend progression: standing page, characteristics panel, Home standing |
| [0033](docs/adr/0033-pact-contract-testing.md) | Pact consumer-driven contracts between the services |
| [0034](docs/adr/0034-frontend-pacts-and-broker.md) | Frontend pacts (consumer `web`), first replacements of hand-written contract tests, no Pact Broker yet |
| [0035](docs/adr/0035-staff-context.md) | Staff context: jobs per asset, agency and permanent staff, hiring, daily payroll |
| [0036](docs/adr/0036-payroll-and-loan-extension.md) | Payroll in the structural profit, loan term extension, wallet `staff` category |
| [0037](docs/adr/0037-frontend-staff-and-loan-extension.md) | Frontend staff page, loan extension, payroll column |
| [0038](docs/adr/0038-services.md) | Passenger services in operations, the services research track, characteristic points |
| [0039](docs/adr/0039-multiple-aircraft-orders.md) | Multiple-aircraft orders, the purchase discount and its cap |
| [0040](docs/adr/0040-frontend-services-orders-crisis.md) | Frontend services page, order quantity, Home crisis card |
| [0041](docs/adr/0041-staff-training-and-managers.md) | Staff levels, training areas, gauges into characteristic points, managers |
| [0042](docs/adr/0042-market-loans-rating-and-forecast.md) | Financial-markets loans, the credit rating, the structural forecast |
| [0043](docs/adr/0043-frontend-training-market-loans-forecast.md) | Frontend training and managers, market loans, rating and forecast |
| [0044](docs/adr/0044-cargo-context.md) | Cargo context: freighters' tonnes, rates, cargo services, the daily cargo settlement |
| [0045](docs/adr/0045-cargo-upstream-and-staff-perks.md) | Cargo research track, freighters in fleet, the passenger demand penalty, staff research perks |
| [0046](docs/adr/0046-frontend-cargo.md) | Frontend cargo page, freighters in the fleet forms, staff perks |

## Layout

```
libs/
  domain-core/          AggregateRoot, DomainEvent, DomainException (pure Java)
  outbox/               Transactional outbox, relay, inbox (processed_event), advisory locks
  contract-testing/     Test-only Pact helpers: our envelope as a pact, wire envelopes, Kafka records
contracts/
  pacts/                <consumer>-<provider>.json: committed V4 pact files (regenerated, never hand-edited)
  README.md             the pact layout, naming rules and commands
services/
  gateway-service/      WebFlux gateway: JWT validation, routes /api/** to the services   :8080
  auth-service/         Identity: register/login, issues JWTs, publishes UserRegistered    :8081
  player-service/       Player: created from UserRegistered, profile updates               :8082
  wallet-service/       Wallet: balances, credit/debit commands and answers                :8083
  home-view-service/    Home screen read model (GET /api/home/me), projects all events     :8084
  world-service/        World: game clock, airports, countries and airport markets         :8085
  network-service/      Network: hubs, paid audits, discounted routes (wallet sagas)       :8086
  fleet-service/        Fleet: aircraft catalogue, buying, cabins, route assignment, wear  :8087
  operations-service/   Operations: fares, demand, daily results, market studies           :8088
  research-service/     Research: R&D tree, daily R$ budget, the Lab (R$ to cash)           :8090
  progression-service/  Progression: stars, daily ranking, characteristic points          :8089
  banking-service/      Banking: banks, daily rates, loans and weekly installments         :8091
  staff-service/        Staff: jobs per asset, agency/permanent staff, hiring, payroll     :8092
  cargo-service/        Cargo: tonnes and rates per route, cargo services, daily settlement :8093
frontend/web/           Vite + React + TypeScript (Home, Network, Fleet, Operations, Research, Bank, Standing, Staff, Services, Cargo) :3000
docker-compose.yml      postgres + kafka + all services + frontend
docker-compose-small.yml  postgres + kafka only, for services run on the host
scripts/e2e-smoke.sh    end-to-end smoke test through the gateway (curl + jq; used by CI)
scripts/local/          PowerShell: start/stop/status of the services on the host
```

Gateway routes: `/api/auth/**` → auth, `/api/players/**` → player, `/api/wallets/**` → wallet,
`/api/home/**` → home-view, `/api/world/**` → world, `/api/network/**` → network,
`/api/fleet/**` → fleet, `/api/operations/**` → operations, `/api/research/**` → research,
`/api/banking/**` → banking, `/api/progression/**` → progression, `/api/staff/**` → staff,
`/api/cargo/**` → cargo. Every route except `/api/auth/**` needs a valid JWT.

Services reach each other through fixed Docker Compose names; there is no service discovery.
Contexts integrate through Kafka events (topics `<context>.<aggregate>.events.v1`), never by
reading each other's tables.

## Run everything with Docker

```bash
cp .env.example .env   # edit values if you want
docker compose up --build
```

- Frontend: http://localhost:3000
- Gateway: http://localhost:8080
- Services (direct): auth 8081, player 8082, wallet 8083, home-view 8084, world 8085,
  network 8086, fleet 8087, operations 8088, progression 8089, research 8090, banking 8091,
  staff 8092, cargo 8093
- Kafka: localhost:9092
- Postgres: localhost:5433 (db/user/password from `.env`). It is mapped off the default 5432
  because a native Postgres install already listens there on the dev machine.

Try the full path:

```bash
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"pilot1","email":"pilot1@example.com","password":"password123"}'

TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"pilot1","password":"password123"}' | jq -r .token)

curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/home/me
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/world/airports
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/world/continents
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/world/countries/AE/airports
```

Or open http://localhost:3000, register, and use the Home, Profile, Network (`/network`), Hubs
(`/hubs`) and Fleet (`/fleet`) pages. A new player first chooses a **hub** (the first one is
free; Home asks for it). Every route starts at one of your hubs: on `/network/new` you browse the
**airport browser** (continent, then country, then that country's airports with yearly
passengers, traffic stars, runway category, tax per flight and distance), can pay for an
**audit** of a destination (traffic, tax, weekly demand per class), and open the route. Route
prices carry a **discount** per hub that shrinks with every route opened there, so buying
another hub on `/hubs` restarts it. Routes closer than 100 km are refused. A route costs cash and
shows up on the Home globe once the wallet has paid for it. On `/fleet` you pick one of your
routes to see which aircraft models fit it (range and runway category), buy one with a cabin
layout, assign it to a route for a number of weekly round trips and pay for its checks as it
wears. Home's Fleet button shows how many aircraft you own and how many have no route.

World's airport answer (`GET /api/world/airports/{iata}`) includes `runwayCategory` (1..10,
derived from the longest runway; ADR 0012): an aircraft model needs at least its own category
at both ends of a route. Since ADR 0014 it also includes `countryName`, `continent`,
`annualPassengers`, `trafficStars` (1..5) and `taxPerFlight`, and World serves the browser:
`GET /api/world/continents`, `/api/world/continents/{code}/countries` and
`/api/world/countries/{code}/airports`. Network's hub, quote and audit calls are
`/api/network/hubs` (`/quote?iata=`), `/api/network/routes/quote?from=&to=` and
`/api/network/audits` (ADR 0015).

Watch events:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic identity.user.events.v1 --from-beginning \
  --formatter-property print.key=true --formatter-property print.headers=true
```

## Fast local iteration

Run the infrastructure in Docker and a service on the JVM with the `local` profile:

```bash
docker compose up -d postgres kafka
./gradlew :services:auth-service:bootRun --args="--spring.profiles.active=local"
./gradlew :services:gateway-service:bootRun --args="--spring.profiles.active=local"
```

Frontend (Node 24; `@pact-foundation/pact` 17 needs Node 22 or newer):

```bash
cd frontend/web
npm install
npm run dev      # :3000, proxies /api to the gateway on :8080
```

## Run locally (services on the host, Postgres and Kafka in Docker)

Only PostgreSQL and Kafka run in Docker (`docker-compose-small.yml`); every Spring service runs
from a terminal with Gradle `bootRun` and the `local` profile. The full stack file
`docker-compose.yml` is unchanged. Windows PowerShell 5.1, from the repo root:

```powershell
Copy-Item .env.example .env                          # once; .env is gitignored
docker compose -f docker-compose-small.yml up -d     # Postgres :5433, Kafka :9092
.\scripts\local\start-all.ps1                        # all services, world first, gateway last
cd frontend\web; npm install; npm run dev            # http://localhost:3000
```

Stop:

```powershell
.\scripts\local\stop-all.ps1                         # only the processes start-all recorded
docker compose -f docker-compose-small.yml down      # keeps the data
```

- `start-all.ps1 -Only world,network` starts a subset, `-NoGateway` leaves the gateway out,
  `-SkipBuild` skips the upfront Gradle build. Logs: `logs\local\<service>.log`, process ids:
  `logs\local\pids.txt`.
- `.\scripts\local\status.ps1` shows UP/DOWN per port and the last log line of each service.
- If PowerShell refuses to run scripts, allow them for this session:
  `Set-ExecutionPolicy -Scope Process Bypass`.
- Reset all data (database and Kafka topics): `docker compose -f docker-compose-small.yml down -v`.
- Both compose files publish 5433 and 9092: stop one stack before starting the other. Their
  containers and volumes are separate (project `airline-manager-small`).
- `start-all.ps1` starts research (8090) and banking (8091) with the others (`-Only research,banking`
  for just those two). Researches run in real time (5 min to 3 h); to try the tree quickly, set
  `RESEARCH_DURATION_DIVISOR=60` in `.env` (every duration divided by 60, never below 1 s).

Run one service alone, for example to debug it:

- Terminal: `. .\scripts\local\load-env.ps1` (loads `.env` into this shell), then
  `.\gradlew.bat :services:world-service:bootRun`.
- IntelliJ: in the service's Spring Boot or Gradle run configuration, set the active profile to
  `local` and the environment variables from `.env` (IntelliJ's ".env files" field under
  Environment variables, or the EnvFile plugin, or paste the variables). Each service's
  `application-local.yml` also has working defaults, so `local` alone is enough for a database
  `airline_manager` with user and password `airline`.

| Service | Port | Gradle project |
|---|---|---|
| gateway | 8080 | `:services:gateway-service` |
| auth | 8081 | `:services:auth-service` |
| player | 8082 | `:services:player-service` |
| wallet | 8083 | `:services:wallet-service` |
| home-view | 8084 | `:services:home-view-service` |
| world | 8085 | `:services:world-service` |
| network | 8086 | `:services:network-service` |
| fleet | 8087 | `:services:fleet-service` |
| operations | 8088 | `:services:operations-service` |
| progression | 8089 | `:services:progression-service` |
| research | 8090 | `:services:research-service` |
| banking | 8091 | `:services:banking-service` |
| staff | 8092 | `:services:staff-service` |
| cargo | 8093 | `:services:cargo-service` |
| frontend (Vite) | 3000 | `frontend/web` |
| Postgres | 5433 | Docker |
| Kafka | 9092 | Docker |

## Build and test

```bash
./gradlew build              # compile, unit, web-slice, ArchUnit and Pact provider tests
./gradlew integrationTest    # Testcontainers tests (Postgres, Kafka); needs Docker
./gradlew pactConsumerTests  # regenerate every consumer pact in contracts/pacts (commit the result)
./gradlew :services:operations-service:pactConsumerTests   # one consumer's pacts only
cd frontend/web && npm test  # Vitest (excludes the *.pact.test.ts files)
cd frontend/web && npm run test:pact   # regenerate the frontend's pacts contracts/pacts/web-*.json (commit the result)
```

**Pact contracts** ([ADR 0033](docs/adr/0033-pact-contract-testing.md),
[contracts/README.md](contracts/README.md)). Every event a service consumes, and World's airport
API used by network, fleet and operations, is a consumer-driven contract. Consumer tests (tag
`pact-consumer`, in `src/test/.../contract/pact`) write `contracts/pacts/<consumer>-<provider>.json`
and run only through `pactConsumerTests`, which first deletes that consumer's files. Provider tests
(tag `pact-provider`) read the folder and run in `./gradlew build`. When you change what a consumer
reads, run its `pactConsumerTests` and commit the changed pact files with the code: CI regenerates
them and fails if `contracts/pacts` differs. No Pact Broker is used yet
([ADR 0034](docs/adr/0034-frontend-pacts-and-broker.md): one repository, one commit per release).

The frontend is consumer `web` ([ADR 0034](docs/adr/0034-frontend-pacts-and-broker.md)): each api
module has a `<module>.pact.test.ts` that calls the real api function against the Pact mock server, so
the request is the one the app sends and the answer goes through the real zod schema. `npm run
test:pact` deletes `contracts/pacts/web-*.json` and writes them again; each service verifies its
`web-<service>.json` in `WebHttpPactProviderTest` during `./gradlew build`. When a screen reads a new
field or calls a new endpoint, add the interaction and the provider `@State`, run both, and commit.

## CI/CD

[`.github/workflows/ci.yml`](.github/workflows/ci.yml) runs on every pull request and push to
`main`:

1. **Backend:** `./gradlew build` (unit, web-slice, ArchUnit, Pact provider verifications).
2. **Integration:** `./gradlew integrationTest` (Testcontainers on the runner's Docker).
3. **Contracts (`contracts`):** after the backend, `./gradlew pactConsumerTests`, then (Node 24) `npm ci`
   and `npm run test:pact` in `frontend/web`, then `git status --porcelain` and `git diff --exit-code`
   on `contracts/pacts`: a consumer change committed without its regenerated pact fails the job.
4. **Frontend:** Node 24, `npm ci`, `npm test`, `npm run build`.
5. **End-to-end (`e2e`):** after backend and frontend pass, `docker compose build` (up to 3
   attempts) and `docker compose up -d` on the runner, wait for the gateway and every service, then [`scripts/e2e-smoke.sh`](scripts/e2e-smoke.sh): register,
   Home ready, world browser, free first hub, route quote and paid audit, discounted routes,
   the 100 km rule, buy an aircraft, close a route, a settled day (round 7), a loan, a locked
   model and its research (round 8), loan charges in the structural profit, the standing, the
   ranking, the spending level and Home's standing (round 9), staff jobs, hiring, payroll in the
   structural profit, retirement errors and the loan extension (round 10), the twelve services, a
   setting change with its cooldown and lock, and a 3-aircraft order with its discount and one debit
   (round 11), training to entry, professional and manager with the managers' cover and saving, the
   credit rating, the four-day structural forecast and a market loan judged on its forecast day (round 12),
   cargo locked then researched, a freighter flying a settled cargo day, the passenger demand penalty
   and the staff hiring perk (round 13).
   Logs of every service are printed on failure. It does not gate the image job yet.
6. **Images:** builds a Docker image for each service and the frontend. The service images use
   [`services/ci-runtime.Dockerfile`](services/ci-runtime.Dockerfile) and the jars that the backend job
   built, so no image build downloads dependencies from Maven Central. On a push to `main`
   they are pushed to `ghcr.io/<owner>/airline-manager-<service>`, tagged `sha-<commit>` and
   `latest`. Pull requests build the images but do not push them.

Images are private by default on ghcr.io; change visibility in the package's settings if needed. If a push fails
with `denied: permission_denied: write_package`, give this repository the role Write in that package: Package
settings > Manage Actions access.

**Demo on Railway:** [`scripts/railway`](scripts/railway/README.md) deploys these images for a short demo
and removes everything afterwards.

## Database

One Postgres database (`airline_manager`), **one schema per service**: `public` (auth),
`player`, `wallet`, `home_view`, `world`, `network`, `fleet`, `operations`, `research`, `banking`, `progression`, `staff`, `cargo`. Each service owns its Flyway migrations under
`services/<service>/src/main/resources/db/migration`; never edit an applied migration.

## Adding a service

Follow the checklist in ARCHITECTURE.md section 12: an ADR, `settings.gradle.kts`,
`docker-compose.yml`, a gateway route, `outbox_event` / `processed_event` in the first
migration, and an `ArchitectureTest`.
