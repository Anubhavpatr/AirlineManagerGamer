# CLAUDE.md

Airline Manager: a browser airline-management game. Java 21 / Spring Boot microservices,
PostgreSQL + Flyway, Kafka (transactional outbox), React + TypeScript frontend, Docker Compose.

**Before writing any code, read [`ARCHITECTURE.md`](ARCHITECTURE.md).** It defines the
bounded contexts, the hexagonal package layout, the outbox/Kafka rules and the Home screen read
model. Section 13 is written for you.

## The rules you will most often need

- Code goes in `services/<ctx>-service/src/main/java/com/airlinemanager/<ctx>/` under
  `domain`, `application/port/{in,out}`, `application/service`, `adapter/{in,out}/...`, `config`.
- `domain` is pure Java: no Spring, JPA, Jackson, Kafka, Lombok. `ArchitectureTest` fails the
  build if you break this.
- Application services: load aggregate → call domain method → save → `eventPublisher.publish(aggregate.pullDomainEvents())`,
  all in one `@Transactional` method. Never call `KafkaTemplate` from application or web code.
- Persistence is **JPA only** (Spring Data JPA / `EntityManager`). No `JdbcTemplate` or raw JDBC.
  JPA entities live in `adapter.out.persistence`, separate from domain aggregates, with a mapper
  in the `<Aggregate>PersistenceAdapter`.
- Pessimistic locking, no `@Version`: load an aggregate you change with `PESSIMISTIC_WRITE`; guard
  unique values with an advisory lock (`AdvisoryLocks`). See `docs/adr/0001-pessimistic-locking.md`.
- One aggregate per transaction. Cross-context effects happen through Kafka events.
- No service reads another service's tables or imports another service's classes.
- Domain errors extend `DomainException` with a stable code; the web adapter maps them to
  `ProblemDetail`. No HTTP types outside `adapter.in.web`.
- Schema changes: new Flyway migration `V<n>__<what>.sql`. Never edit an applied migration.
- Event contract changes: follow the versioning rules in ARCHITECTURE.md section 7.
- Use the ubiquitous language (User account ≠ Player ≠ Airline; Wallet, Currency, Route, Hub).

## Reference implementation

`services/auth-service` is the template. To see one use case end to end, read in order:
`AuthController` → `RegisterUserUseCase` → `RegisterUserService` → `UserAccount` →
`UserAccountPersistenceAdapter` → `OutboxDomainEventPublisher` → `libs/outbox/OutboxRelay`.

For a Kafka consumer (idempotent, with DLT), read `services/player-service`:
`UserRegisteredListener` → `CreatePlayerForUserAccountService` (inbox via the `ProcessedEvents` port)
→ `KafkaConsumerConfig`. For an update under a pessimistic lock: `UpdatePlayerProfileService` →
`PlayerPersistenceAdapter.findByIdForUpdate`.

## Commands

```bash
./gradlew build                                   # compile + unit, web-slice and ArchUnit tests
./gradlew :services:auth-service:test             # one service
./gradlew integrationTest                         # Testcontainers tests (Postgres, Kafka); needs Docker
docker compose up --build                         # full stack (postgres, kafka, services, frontend)
docker compose up -d postgres kafka               # infra only, then run a service with:
./gradlew :services:auth-service:bootRun --args="--spring.profiles.active=local"
cd frontend/web && npm install && npm run dev     # frontend on :3000, proxies /api to :8080
cd frontend/web && npm test                       # Vitest unit tests
```

Watch events locally:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic identity.user.events.v1 --from-beginning \
  --formatter-property print.key=true --formatter-property print.headers=true
```

## Definition of done

1. `./gradlew build` passes (including `ArchitectureTest`).
2. New domain behaviour has unit tests without Spring; new use cases have application tests
   with in-memory fakes (see `auth-service` `InMemoryFakes`).
3. New events are listed in ARCHITECTURE.md (context table + topics) with their payload record.
4. New service: added to `settings.gradle.kts`, `docker-compose.yml`, gateway routes, and has
   `outbox_event` / `processed_event` tables in its first migration.
