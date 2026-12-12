# ADR 0023: Upstream changes for operations, and the Home daily result

- Status: accepted
- Date: 2026-12-13
- Implements: section A of the round 7 brief (`docs/next/round-7-brief.md`, frozen).
- Builds on: [ADR 0005](0005-world-context.md) and [ADR 0014](0014-airport-markets-and-home-hubs.md)
  (World airports and market rules), [ADR 0008](0008-network-context.md) and
  [ADR 0015](0015-network-hubs-audits-and-pricing.md) (routes, ACL, audits),
  [ADR 0011](0011-fleet-context.md) and [ADR 0021](0021-weekly-calendar.md) (assignment, calendar),
  [ADR 0004](0004-home-view.md) and [ADR 0012](0012-runway-category-and-home-fleet.md) (Home
  projections), [ADR 0019](0019-database-coordination-and-job-leases.md) (locks, R2).
- Consumer of these changes: ADR 0017 (operations-service, Agent 1). Frontend: ADR 0024 (Agent 3).
- Decision log: `docs/decisions/agent-opsupstream.md`.

## Context

Round 7 makes flying pay. The new Operations context computes demand from both airports' market
size and the route's distance, flies the weekly calendar of every assigned aircraft and settles one
result per player and game day. It runs from Kafka listeners and scheduled jobs, which have no
player token to call World or Fleet with (ADR 0011), so everything it needs must arrive **on the
events** it already consumes. Home must show the last day's result.

Every change below is **additive and optional**: the event versions stay 1, old consumers ignore
the new fields, and new consumers must accept old events without them (ARCHITECTURE.md section 7).

## Decision

### 1. World: market size (no migration)

- A pure `MarketSizeRule` (`world.domain.model`) maps yearly passengers to a `MarketSize` 1..10:
  size 1 plus one for every threshold met. Nine thresholds, positive and strictly increasing,
  configured by `app.world.market.market-size-from` like `traffic-stars-from` (ADR 0014); invalid
  values stop the start-up.
- Defaults (ours, roughly the deciles of the ~250 seeded airports, so each size holds about a tenth
  of them): **1 M, 2.5 M, 5 M, 8 M, 14 M, 20 M, 29 M, 41 M, 57 M**. Examples: 180 k → 1,
  41 M (LGW) → 9, 92 M (DXB) → 10.
- The rule is the third member of `AirportMarketRules`; the two-argument constructor stays and uses
  the default. `AirportView` and `AirportResponse` gain `marketSize` (int, additive). Never stored.

### 2. Network: sizes on the route and on `RouteOpened` (`V7`)

- The World ACL (`WorldAirportCatalogue`) reads `marketSize` into `AirportProfile.marketSize`
  (network's own `MarketSize` value object). The field is **optional**: an older World that does not
  send it gives `null`, so routes still open during a rolling deploy. A size outside 1..10 is
  treated like the other invalid numbers (`503 network.airports_unavailable`).
- Hub and audit snapshots (`AirportMarket`) do not store a size (no migration for them this round).
  So `OpenRouteService` now looks up **both** airports through the ACL, the origin only for its
  size. Both lookups are cached and happen **before** the transaction, as the destination lookup did
  (R2 unchanged; `NoRemoteCallInTransactionRulesTest` and the runtime guard still apply). An origin
  World no longer knows gives an unknown size, not an error.
- `RouteRequester` passes a `RouteMarketSizes(from, to)` (each nullable) to `Route.request`; the
  route keeps it (`V7__route_market_sizes.sql`: `from_market_size`, `to_market_size`, nullable,
  `CHECK 1..10`, no backfill) and puts it on `RouteOpened` when the payment is confirmed.
- `network.RouteOpened` v1 gains `fromMarketSize` and `toMarketSize` (int). An unknown size is
  **left out of the JSON** (`@JsonInclude(NON_NULL)` on those two fields only), so routes requested
  before round 7 publish exactly the round 6 shape. Operations reads a missing size as 5.

### 3. Fleet: everything to fly an assignment on `AircraftAssigned` (no migration)

- `fleet.AircraftAssigned` v1 gains `economy`, `business`, `first` (seats; cabin units are
  `economy + 2 × business + 3 × first`), `cruiseKmh` (the model's), `roundTripMinutes` (one
  rotation, ground time included, ADR 0011) and `distanceKm` (the route replica's).
- The cabin cannot change while assigned (`fleet.aircraft_assigned`), and a schedule change, also on
  the same route, still re-publishes `AircraftUnassigned` (`player`) then `AircraftAssigned` 1 µs
  later (ADR 0021). So one `AircraftAssigned` describes the aircraft's flying until the next
  `AircraftUnassigned`. `AircraftSold` needs nothing: only an unassigned aircraft can be sold.

### 4. Home: the daily result (`V8`)

- `home_operations(player_id PK, game_day DATE, revenue BIGINT NULL, costs BIGINT NULL,
  profit BIGINT, unpaid BOOLEAN, event_at TIMESTAMPTZ)`, one row per player from their first result.
- `OperationsEventsListener` (consumer group `home-view-service`) on `operations.result.events.v1`;
  DLT `operations.result.events.v1.home-view-service.dlt` (declared by Home; the source topic is
  declared by operations-service). Shared error handler: 5 attempts, then the DLT; bad shapes, bad
  dates, a negative amount or an unknown version go to the DLT at once.
- `ProjectOperationsService`: inbox by `eventId` first (a duplicate never locks), then the advisory
  xact lock `home.operations:<playerId>` (`HomeOperationsRepository.lockForProjection`, the same
  approach as every other Home table), load or start empty, apply, save if not stale.
  - `DailyResultSettled`: `revenue`, `costs`, `profit` from the payload, `unpaid = false`.
  - `DailyResultUnpaid`: the payload carries only `amount`, so `profit = −amount` (the loss the
    player owed, a carried loss included), `revenue` and `costs` `null`, `unpaid = true`.
  - Order: a newer `gameDay` wins whatever its real time (settlement may catch up on several days);
    on the same day the later `occurredAt` wins (equal times apply); anything else is
    `STALE_EVENT`.
- `GET /api/home/me` gains `"operations": { "gameDay", "revenue", "costs", "profit", "unpaid" }`
  (ARCHITECTURE.md section 6), `null` until the first result.

### 5. Network audit endpoints deprecated

Market studies move to Operations (`/api/operations/audits`, ADR 0017). Every answer of
`/api/network/audits` (`POST`, `GET`, `GET /{id}`, errors included) now carries
`Deprecation: true` and `Link: </api/operations/audits>; rel="successor-version"`. They keep
working; clients use them only to read old audits. Removal is a later round (ADR 0015 amendment).

## Events (ARCHITECTURE.md section 7)

| Event | Change | Version |
|---|---|---|
| `network.RouteOpened` | + `fromMarketSize`, `toMarketSize` (int 1..10, omitted when unknown) | 1 (additive) |
| `fleet.AircraftAssigned` | + `economy`, `business`, `first`, `cruiseKmh` (int), `roundTripMinutes`, `distanceKm` (long) | 1 (additive) |

New consumer row: `home-view-service` on `operations.result.events.v1`.

## Differences from the brief

1. **Origin lookup.** The brief says Network "already loads both airports through its world ACL";
   it loaded only the destination (the origin came from the hub snapshot). It now looks up the
   origin too, cached and before the transaction, instead of adding a hub migration.
2. **`unpaid` is a boolean, and an unpaid day has `null` revenue and costs.** The brief names the
   field only. `DailyResultUnpaid` carries no revenue or costs, so Home does not invent them. The web
   schema must accept `null` for those two (flagged for Agent 3 and Agent 4).

## Lock inventory (ADR 0019)

One new lock key, in the existing home-view row: `HomeOperationsPersistenceAdapter.lockForProjection`
(advisory xact lock per player, `home.operations`). One lock per transaction. No job.

## Tests

- World: `MarketSizeRuleTest` (every default threshold and its neighbour, custom rules, invariants),
  `MarketPropertiesTest`, web slice and Testcontainers (`marketSize` of every seeded airport equals
  the rule's).
- Network: `RouteTest`, `RouteUseCasesTest` (sizes looked up, stored, published; unknown sizes),
  `WorldAirportCatalogueTest` (optional, out of range), `OutboxDomainEventPublisherTest` (payload
  with, without and with one size; JSON read with and without the fields), `AuditControllerTest`
  (deprecation headers); Testcontainers `RouteMarketSizesIntegrationTest` (RouteOpened with and
  without sizes over Kafka, audit headers over HTTP) and `RouteMarketSizesMigrationTest` (V7 on
  round 6 rows).
- Fleet: domain (fields on assign and on a reschedule's re-published Assigned), payload contract
  with and without the new fields, Testcontainers check of the published payload.
- Home: `HomeOperationsTest`, `ProjectOperationsServiceTest` (settled, unpaid, stale day, same-day
  order, duplicate, null before the first), `OperationsEventsListenerTest` (fixtures from the
  brief's event table), `HomeControllerTest`; Testcontainers `HomeViewOperationsIntegrationTest`
  (through Kafka, DLT) and `HomeOperationsMigrationTest` (V8 on round 6 rows).

## Consequences

- Routes opened before round 7 never get sizes: Operations uses 5 for them until the route is
  closed and opened again. A backfill would need World's numbers in a Network migration; not worth it.
- World's market-size thresholds are now an input to revenue: retuning them changes demand only
  for routes requested afterwards (the size is stored at request time, like the rest of the snapshot).
- Every route request makes one more World lookup the first time an origin is seen per process.
- `AircraftAssigned` is larger; Home's fleet listener ignores the new fields.
