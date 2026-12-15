# ADR 0044: Cargo context (markets, rates, cargo services, the daily cargo settlement)

- Status: accepted
- Date: 2026-12-15
- Builds on: [ADR 0001](0001-pessimistic-locking.md) (pessimistic locking),
  [ADR 0006](0006-wallet-credit-debit.md) (wallet commands),
  [ADR 0017](0017-operations-context.md) (game days, the daily settlement),
  [ADR 0018](0018-outbox-relay-mini-transactions.md) and
  [ADR 0019](0019-database-coordination-and-job-leases.md) (job leases, `SKIP LOCKED` claims),
  [ADR 0033](0033-pact-contract-testing.md) and [ADR 0034](0034-frontend-pacts-and-broker.md) (pacts),
  [ADR 0038](0038-services.md) (the passenger services this mirrors).
- Contract: `docs/next/round-13-brief.md` Part 1 (frozen). The other side (research, freighters, the penalty in
  operations) is ADR 0045, the frontend ADR 0046.
- Decision log: `docs/decisions/agent-cargo.md`.

Every rule is marked **(source)** when the source game describes it and **(ours)** when it is our design.

## Context

**(source)** Cargo is an activity of its own. A research opens it, then freighters with a capacity in tonnes and cargo
services. The services have two groups and five settings each with a neutral middle, the ends need research, and
specialised services cost passenger demand. Two cargo characteristics run from 0 to 1,000.

Until now `GEN-CARGO-1` was stored and published, but nothing read it. Operations sells seats: its markets, fares,
services and results are all per passenger class. Tonnes have their own demand, price, costs and daily result.

## Decision

A new service `cargo-service` (package `com.airlinemanager.cargo`, port 8093, schema `cargo`, gateway `/api/cargo/**`,
topic `cargo.services.events.v1` keyed by `playerId`), wired like staff-service.

### Model

| Aggregate | Identity | Holds | Tables |
|---|---|---|---|
| `CargoMarket` | route | the route's terms, its rate history and cooldown, `OPEN` or `CLOSED` | `cargo_route`, `cargo_rate_history` |
| `CargoServices` | player | the six settings and their history | `cargo_services`, `cargo_service_setting` |
| `CargoDay` | player and game day | one day's result and its one wallet request | `cargo_day` |

- `cargo_cursor` is the settlement job's work row per player. `freighter_segment`, `cargo_unlock` and `game_clock` are
  replicas.
- A market is created with its route, unlocked or not. A close that arrives before the open leaves a tombstone.
- The six services are one aggregate, because the passenger demand penalty adds up two of them.
- The service catalogue is a domain constant (`CargoServiceCatalogue`), not a table.

### Demand, rate and result (ours)

Per route, game day and direction, in whole tonnes and whole CASH, every division rounded down:

- `demandPerDay = (fromMarketSize + toMarketSize) × band`: 3 below 1,000 km, 5 up to 3,999 km, 7 from 4,000 km.
- `referenceRate = 60 + distanceKm / 10`. The rate starts there and may be set from half (rounded up) to twice it.
- The rate moves the demand by `clamp(20,000 − 10,000 × rate / referenceRate, 0, 15,000)` basis points: at half the
  reference rate 150 % of the demand, at twice it none.
- `COVERAGE` moves the captured demand by ±10 %, `TRANSIT` the revenue by ±10 %.
- Both legs together carry `2 × min(captured demand, capacity)`. Capacity is the tonnes of the departures that really
  took place on that day.
- A round trip costs `2 × (150 + tonnes of capacity × km / 40)`, full or empty. The services cost
  `max(0, Σ settings)` CASH per tonne carried.

Example: DXB-LHR, 5,492 km, both market sizes 10, one daily 60 t freighter at the reference rate. Demand is 140 t, so
the freighter flies full: 120 t × 609 = 73,080 revenue, 16,776 flight costs, net 56,304.

### Changes apply tomorrow

A rate or setting changes from the next game day, at most once per 24 game hours per route or service. So everything the
settlement reads about a finished day is fixed, and it needs no lock on markets or services.

### Daily settlement

Job `cargo.settlement` (default every 30 s) settles the last complete game day of every player who may use cargo:

1. The cursor is created by the `CARGO_UNLOCKED` event at that game day, so a player without cargo is never claimed.
2. One mini transaction per player locks the cursor with `SKIP LOCKED`, writes the `cargo_day` row and its wallet
   command, and moves the cursor past the day.
3. A positive net is credited (`cargo.revenue`), a negative one debited (`cargo.loss`), zero is settled at once.
4. The wallet's answer makes the day `SETTLED`. A refused loss stays `UNPAID`: it is not retried or carried over (ours).
5. A player more than one day behind skips to yesterday. The days in between get no row (ours, as staff's payroll).

The request id is a UUID v5 of `cargo:<playerId>:<gameDay>`, so the wallet never books a day twice.

### The passenger demand penalty

`BONDED_WAREHOUSE` and `NIGHT_FREIGHTER_SLOTS` cost 100 basis points of passenger demand per positive step, 0 to 400 in
total. Cargo publishes `cargo.CargoServicesChanged` when a change moves the next game day's penalty, and only then.
Operations applies it.

## Consequences

- A freighter assignment or route event that arrives after its day was settled does not change that day, as in
  operations.
- Cargo is not part of the structural profit, the stars, the ranking or the forecast yet. It moves there in round 14
  or later, together with belly cargo and the cargo bonus.
- The wallet's answer carries no news for the player besides the row's status: an `UNPAID` day is a loss the player
  did not pay.

## Alternatives considered

- **Cargo inside operations.** Rejected: tonnes, rates and cargo services are a language of their own, and operations
  already has the largest model. The price is a second copy of the freighters' segments.
- **One aggregate per service,** as operations' passenger services. Rejected: two services changed at the same time
  could each publish a penalty that misses the other.
- **Carrying a refused loss into the next day,** as operations does. Rejected by the brief: cargo stays simple until it
  is part of the structural profit.
