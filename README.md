# Airline Manager

A browser-based airline management game: Java 21 / Spring Boot microservices (DDD, hexagonal),
PostgreSQL with Flyway, Kafka with a transactional outbox, and a React + TypeScript frontend,
all runnable with Docker Compose.

**Read [`ARCHITECTURE.md`](ARCHITECTURE.md) before changing code.** It defines the bounded
contexts, package layout, messaging rules and the Home screen read model. Decisions are recorded
in [`docs/adr/`](docs/adr/).

## Layout

```
libs/
  domain-core/          AggregateRoot, DomainEvent, DomainException (pure Java)
  outbox/               Transactional outbox, relay, inbox (processed_event), advisory locks
services/
  gateway-service/      WebFlux gateway: JWT validation, routes /api/** to the services   :8080
  auth-service/         Identity: register/login, issues JWTs, publishes UserRegistered    :8081
  player-service/       Player: created from UserRegistered, profile updates               :8082
  wallet-service/       Wallet: balances, credit/debit commands and answers                :8083
  home-view-service/    Home screen read model (GET /api/home/me), projects all events     :8084
  world-service/        World: game clock and airport reference data                       :8085
  network-service/      Network: routes between airports, paid through the wallet saga     :8086
  fleet-service/        Fleet: aircraft catalogue, buying, cabins, route assignment, wear  :8087
frontend/web/           Vite + React + TypeScript (Home, Profile, Network, Fleet pages)    :3000
docker-compose.yml      postgres + kafka + all services + frontend
```

Gateway routes: `/api/auth/**` → auth, `/api/players/**` → player, `/api/wallets/**` → wallet,
`/api/home/**` → home-view, `/api/world/**` → world, `/api/network/**` → network,
`/api/fleet/**` → fleet. Every route except `/api/auth/**` needs a
valid JWT.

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
  network 8086, fleet 8087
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
```

Or open http://localhost:3000, register, and use the Home, Profile, Network (`/network`) and
Fleet (`/fleet`) pages. On `/network` you open a route between two airports; it costs cash and
shows up on the Home globe once the wallet has paid for it. On `/fleet` you pick one of your
routes to see which aircraft models fit it (range and runway category), buy one with a cabin
layout, assign it to a route for a number of weekly round trips and pay for its checks as it
wears. Home's Fleet button shows how many aircraft you own and how many have no route.

World's airport answer (`GET /api/world/airports/{iata}`) includes `runwayCategory` (1..10,
derived from the longest runway; ADR 0012): an aircraft model needs at least its own category
at both ends of a route.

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

Frontend:

```bash
cd frontend/web
npm install
npm run dev      # :3000, proxies /api to the gateway on :8080
```

## Build and test

```bash
./gradlew build              # compile, unit, web-slice and ArchUnit tests
./gradlew integrationTest    # Testcontainers tests (Postgres, Kafka); needs Docker
cd frontend/web && npm test  # Vitest
```

## CI/CD

[`.github/workflows/ci.yml`](.github/workflows/ci.yml) runs on every pull request and push to
`main`:

1. **Backend:** `./gradlew build` (unit, web-slice, ArchUnit).
2. **Integration:** `./gradlew integrationTest` (Testcontainers on the runner's Docker).
3. **Frontend:** `npm ci`, `npm test`, `npm run build`.
4. **Images:** builds a Docker image for each service and the frontend. On a push to `main`
   they are pushed to `ghcr.io/<owner>/airline-manager-<service>`, tagged `sha-<commit>` and
   `latest`. Pull requests build the images but do not push them.

Images are private by default on ghcr.io; change visibility in the repository's Packages
settings if needed. Deploying the images to a server is not automated yet.

## Database

One Postgres database (`airline_manager`), **one schema per service**: `public` (auth),
`player`, `wallet`, `home_view`, `world`, `network`, `fleet`. Each service owns its Flyway migrations under
`services/<service>/src/main/resources/db/migration`; never edit an applied migration.

## Adding a service

Follow the checklist in ARCHITECTURE.md section 12: an ADR, `settings.gradle.kts`,
`docker-compose.yml`, a gateway route, `outbox_event` / `processed_event` in the first
migration, and an `ArchitectureTest`.
