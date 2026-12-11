# Airline Manager

Monorepo foundation for a browser-based airline management game: Java/Spring Boot microservices,
a Postgres database managed with Flyway, a React frontend, all containerized with Docker.

This is the **minimal foundation** step: one gateway, one real service (`auth-service`), Postgres,
and a bare React shell. More game services (fleet, routes, economy, etc.) get added incrementally.

## Layout

```
services/
  gateway-service/   Spring WebFlux reverse proxy. Routes /api/auth/** -> auth-service.
  auth-service/       Register/login against Postgres, issues JWTs. Flyway-managed schema.
frontend/web/         Vite + React + TypeScript.
docker-compose.yml    postgres + auth-service + gateway-service + frontend.
```

No service discovery (Eureka/Config Server) is used — services find each other via fixed
Docker Compose service names (`postgres`, `auth-service`, `gateway-service`). Keeps startup fast
and the moving parts few; add real discovery later if/when the service count justifies it.

## Run everything with Docker

```bash
cp .env.example .env   # already done; edit values if you want
docker compose up --build
```

- Frontend: http://localhost:3000
- Gateway: http://localhost:8080
- auth-service (direct): http://localhost:8081
- Postgres: localhost:5433 (db/user/password from `.env`) — mapped off the default 5432 because
  a native Postgres install is already listening on that port on this machine

Test the full path end-to-end:

```bash
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"pilot1","email":"pilot1@example.com","password":"password123"}'

curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"pilot1","password":"password123"}'
```

Or open http://localhost:3000 and use the Register/Login form.

## Fast local iteration (no full container rebuild)

Each service has a `local` Spring profile that talks to a Postgres container running on
localhost, while the service itself runs directly on the JVM for fast restarts:

```bash
docker compose up -d postgres

./gradlew :services:auth-service:bootRun --args="--spring.profiles.active=local"
./gradlew :services:gateway-service:bootRun --args="--spring.profiles.active=local"
```

Both services disable the JMX endpoint and expose only the `health` actuator endpoint to trim
startup overhead. (`spring.main.lazy-initialization` was deliberately left off — with Flyway +
JPA together, global lazy init can defer the Flyway migration bean past Hibernate's schema
validation and cause a spurious "missing table" failure on boot.)

For the frontend:

```bash
cd frontend/web
npm install
npm run dev
```

Vite's dev server proxies `/api/*` to `http://localhost:8080` (see `vite.config.ts`), so the
gateway (running via `bootRun` or Docker) must be up.

## Database

A single Postgres container (`airline_manager` database) is shared for now since there's only one
real service. Flyway migrations live per-service under
`services/<service>/src/main/resources/db/migration`. When a second service needs its own
tables, give it its own database (or at minimum its own Flyway schema/history table) on the same
Postgres container rather than sharing `auth-service`'s migration history.

## Adding the next service

1. `services/<name>/` with its own `build.gradle.kts`, `Dockerfile`, and Flyway migrations.
2. Add it to root `settings.gradle.kts`.
3. Add a route for it in `gateway-service`'s `ProxyController` (or a new one, following the same
   pattern) and a `docker-compose.yml` entry.
