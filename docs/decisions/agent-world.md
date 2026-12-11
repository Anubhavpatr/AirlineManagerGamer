# Decisions log: Agent 1, phase 5a (World context)

Choices made under the standing approval ("Recommended" option chosen without asking).

| # | Question | Options | Chosen | Why |
|---|---|---|---|---|
| 1 | Clock settings source | (a) config `app.world.speed` / `app.world.epoch` (Recommended); (b) admin API | (a) speed 60, epoch 2066-01-01T00:00:00Z, env `WORLD_SPEED` / `WORLD_EPOCH` | Recommended in the brief; speed stays configurable for a real-time and a fast mode. |
| 2 | How the world is created | (a) idempotently at start-up under an advisory lock (Recommended); (b) by migration | (a) `ApplicationRunner` in `adapter.in.startup` → `StartGameWorldUseCase` | Publishes `GameWorldStarted` through the outbox like any use case; safe with replicas (ADR 0001). |
| 3 | Config changed after the world started | (a) ignore, keep the running clock (Recommended); (b) update speed silently | (a) | Changing speed must re-anchor the clock or game time jumps; that is a future use case with its own event. |
| 4 | World identity | (a) fixed id `main`, `CHECK (id = 'main')` (Recommended); (b) UUID | (a) | One world; the id is the Kafka key, so a readable constant helps. |
| 5 | Speed bounds | 1 .. 86,400 game s per real s | `GameSpeed` value object | 1 = real time; 86,400 = one game day per real second is a sane ceiling. |
| 6 | Payload time format | (a) ISO-8601 strings (Recommended); (b) epoch millis | (a) | Matches `occurredAt` in the envelope; readable on the topic. |
| 7 | Airports | (a) read-only, seeded by migration, no events (Recommended); (b) CRUD API | (a) 122 airports in `V2` | Reference data; corrections are new migrations. |
| 8 | Airport is an aggregate? | (a) entity of reference data (Recommended); (b) `AggregateRoot` | (a) | Never changes at runtime and records no events. |
| 9 | Airport list shape | (a) plain JSON array ordered by IATA, no paging (Recommended); (b) paged | (a) | ~120 rows; add paging when the data grows. |
| 10 | `?q=` matching | case-insensitive "contains" on name, city, IATA; wildcards escaped; max 100 chars | as stated | Predictable search box behaviour; no LIKE injection. |
| 11 | Path IATA in lower case | (a) accept and upper-case (Recommended); (b) 400 | (a) `Iata.parse` | Friendlier API; the value object itself stays strict. |
| 12 | Clock before start / missing row | 503 `world.not_started` | as stated | Only possible during the very first start-up. |
| 13 | home-view `gameTime` | (a) consume `GameWorldStarted`, cache in one row, compute at read time (Recommended); (b) HTTP call | (a) `game_clock` table, migration `V2` | No synchronous HTTP; Home works while world-service is down. |
| 14 | Where home-view reads game time | (a) new `GetGameTimeQuery` called by `HomeController` (Recommended); (b) change `GetHomeDashboardQuery`'s return type | (a) | (b) would change `GetHomeDashboardService`'s constructor and return type and force edits to `ProjectionServicesTest`, which Agent 2 is likely editing. (a) leaves `GetHomeDashboardService` untouched and needs a 3-line change in `HomeController` (not on my list, not owned by Agent 2). |
| 15 | home-view topic constants | (a) new `WorldEvents` class (Recommended); (b) add to `SourceEvents` | (a) | `SourceEvents` belongs to Agent 2. |
| 16 | home-view test fakes | (a) new `InMemoryGameClockRepository` file (Recommended); (b) extend `InMemoryFakes` | (a) | Avoids a merge conflict in `InMemoryFakes`; new integration test file for the same reason. |
| 17 | ARCHITECTURE.md scope | World rows, topics, event catalogue, consumer table row, roadmap row 5 | plus the world-only bullet in section 6 ("Game time is not stored…") and `world` in the section 9 schema list | Those two sentences were wrong/incomplete without the World context; nothing wallet-related was touched. |
