# ADR 0026: Research context (research tree, daily R$ budget, the Lab)

- Status: accepted
- Date: 2026-12-13
- Builds on: [ADR 0001](0001-pessimistic-locking.md) (pessimistic locking),
  [ADR 0006](0006-wallet-credit-debit.md) (wallet requests and answers),
  [ADR 0018](0018-outbox-relay-mini-transactions.md) and
  [ADR 0019](0019-database-coordination-and-job-leases.md) (job leases, `SKIP LOCKED` claims, no
  remote call in a transaction), [ADR 0017](0017-operations-context.md) (game clock replica, payment
  timeout job).
- Contract: `docs/next/round-8-research-loans-brief.md` section A (frozen).
- Decision logs: `docs/decisions/agent-research.md` (the service), `docs/decisions/agent-finish.md`
  (tests and wiring added after the merge).
- Consumers of its event: [ADR 0027](0027-banking-context.md) (banks) and
  [ADR 0028](0028-research-upstream-unlocks-and-discounts.md) (aircraft models, study discounts).

Every rule is marked **(source)** when the source game describes it and **(ours)** when it is our
design.

## Context

**(source)** The player spends research dollars (R$) on a research tree. General research opens
banks, improves the Lab, lowers audit and simulation fees and grants bonus points. Aircraft
research unlocks aircraft models, in two branches by manufacturer. The Lab converts spare R$ into
dollars at a rate that changes.

Before round 8 the wallet already held a `RESEARCH_POINTS` currency, but nothing credited or spent
it, every aircraft model could be ordered, and study fees were fixed.

## Decision

A new bounded context **Research** in `research-service` (port 8090, schema `research`, gateway
`/api/research/**`, consumer group `research-service`). It follows the auth-service template:
hexagonal packages, JPA only, transactional outbox, inbox, job leases.

### Money

- **(source)** Research is paid in R$; the Lab turns unused R$ into dollars.
- **(ours)** R$ is the wallet's `RESEARCH_POINTS` currency. Research-service never keeps a balance:
  it sends `wallet.DebitRequested` / `wallet.CreditRequested` through its outbox and reads the
  answers on `wallet.wallet.events.v1`, matched by `requestId`.
- **(ours)** Daily budget: `200,000 + 100,000 × labLevel` R$ per game day (`labLevel` 0..4), reason
  `research.budget`, `requestId` = UUID v5 of `research:<playerId>:<gameDay>`, so a day is never
  paid twice. Days are credited up to and including the current game day; at most the 7 most recent
  days are caught up. Without the game clock nothing is credited.

### Aggregates and tables

| Aggregate | Tables | Guards |
|---|---|---|
| `PlayerResearch` | `player_research`, `research_progress` (only `PAYMENT_PENDING`, `IN_PROGRESS`, `DONE` rows; `LOCKED` and `AVAILABLE` are derived), `research_payment` | one active research per player (partial unique index plus the row lock), prerequisites, purchase saga, completion and its effects |
| `LabConversion` | `lab_conversion` | the Lab saga; one live conversion per player and game day |
| work rows | `research_cursor`, `game_clock` | budget progress; game days |
| reference data | `research_item`, `research_prerequisite` (seeded in V1) | the tree, read-only |

The tree is **data** evaluated by one domain rule set (`ResearchTree`). A unit test parses V1 and
compares it with the brief's tree built in Java, so the seed cannot drift.

### The tree

- **(source)** General research has several levels; a level opens when several researches of the
  open levels are done; each level of one kind improves the previous one; a bonus needs every other
  item of its level. **(ours)** Four levels; level `n+1` needs at least 3 non-bonus items of level
  `n` done; `BANK`, `LAB`, `TEAM`, `OFFICE` are chains; costs, durations and effect sizes as in the
  brief (TEAM: audit discount total 10/20/30/40 %, OFFICE: simulation 15/30/45/60 %).
- **(source)** Aircraft research has two branches by manufacturer. **(ours)** WEST = Kestrel and
  Aerolis, EAST = Meridian and Norrsky; KS-40, KS-70 and AL-100 are open from the start; every other
  model has `AIR-<modelId>` costing `floor(price × 0.25)` R$, with a duration by runway category,
  the previous model of its branch (price order) and a general level for categories 8 to 10 as
  prerequisites. An aircraft research's `level` is the general level its category requires.
- **(ours)** Research runs in **real time** (like aircraft delivery). `app.research.duration-divisor`
  (env `RESEARCH_DURATION_DIVISOR`, default 1) divides every duration so CI can run one in seconds.

### Sagas

- **Purchase (ours).** Start → `PAYMENT_PENDING` with `wallet.DebitRequested(RESEARCH_POINTS, cost,
  "research.purchase")` → `WalletDebited` → `IN_PROGRESS` + `ResearchStarted`; `WalletDebitRejected`
  → back to `AVAILABLE`. The first attempt's `requestId` is v5 of `research:<playerId>:<researchId>`
  as the brief says; attempt `k ≥ 2` uses `…:<k>`, because the wallet replays the stored answer for a
  repeated `requestId` and a rejected player could otherwise never buy the item. A free research
  (bonus) sends no debit and starts at once.
- **Payment timeout (ours).** A debit with no answer after `app.research.payment-timeout` (2 min,
  real time) is cancelled; a late `WalletDebited` is refunded (`research.refund`, request id v5 of
  `…:refund`), as in the other sagas.
- **Lab (source: converts R$ to dollars; ours: numbers).** Rate per mille for game day `d` =
  `500 + (FNV-1a-64("lab:" + d) mod 501)` (no stored state, same on every replica), fixed on the
  conversion when requested; minimum 100,000 R$, maximum `1,000,000 × (1 + labLevel)`; one
  conversion per player and game day (`research.lab_limit`, a cancelled one does not count).
  `PAYMENT_PENDING` → debit R$ (`lab.convert`, v5 `lab:<id>:debit`) → `CREDIT_PENDING` → credit CASH
  `floor(rp × rate / 1000)` (`lab.convert`, v5 `lab:<id>:credit`) → `COMPLETED`; a rejected debit or
  the timeout cancels it; a late debit is refunded (`research.refund`).

### Jobs (ADR 0019)

| Lease | Interval | Claim |
|---|---|---|
| `research.budget` | 30 s | `research_cursor` `FOR UPDATE SKIP LOCKED` ≤ 25, one mini transaction per player and game day |
| `research.completion` | 15 s | `player_research` with a due `IN_PROGRESS` child, `SKIP LOCKED` ≤ 25, domain re-check, publishes `ResearchCompleted` |
| `research.payment-timeout` | 15 s | overdue `PAYMENT_PENDING` research and Lab conversions, `SKIP LOCKED` ≤ 25, domain re-check |

### Events (frozen contract)

`research.ResearchCompleted` v1 on `research.research.events.v1` (key `playerId`):
`{ playerId, researchId, track, level, completedAt, effects: [ { kind, ref, value } ] }`. Kinds:
`BANK_UNLOCK` (ref = bank id), `AIRCRAFT_UNLOCK` (ref = model id), `AUDIT_DISCOUNT_PERCENT` and
`SIMULATION_DISCOUNT_PERCENT` (value = the player's new **total**), `LAB_LEVEL`, `CARGO_UNLOCKED`,
`CHARACTERISTIC_POINTS`. Consumers ignore unknown kinds and apply totals idempotently (the larger
total wins; an older `completedAt` is ignored). `research.ResearchStarted` v1
`{ playerId, researchId, startedAt, completesAt }` is informational. Payload records:
`ResearchCompletedPayloadV1`, `ResearchStartedPayloadV1`; the exact JSON is pinned by
`OutboxDomainEventPublisherTest`, and every consumer has a contract test with that JSON.

Consumes: `player.PlayerCreated` (opens the profile and budget cursor), `world.GameWorldStarted`
(game clock), wallet answers to its own requests.

### HTTP API (frozen; the player comes from the JWT, a foreign or malformed id is 404)

`GET /api/research`, `GET /api/research/{researchId}`, `POST /api/research/{researchId}/start`
(202; `research.not_found` 404, `research.locked` / `research.already_done` / `research.busy` 409),
`GET /api/research/lab`, `POST /api/research/lab/conversions` (202;
`research.lab_amount_out_of_range` 400, `research.lab_limit` 409),
`GET /api/research/lab/conversions/{id}`. Additive fields (ours): `requiresGeneral` per item,
`totals.characteristicPoints`. A lock timeout is 503 with `Retry-After`.

### Deferred

**(source)** multiple-purchase discount (needs a quantity on aircraft orders), services research,
staff research, cargo aircraft, a bonus currency for a better Lab rate. `CARGO_UNLOCKED` and
`CHARACTERISTIC_POINTS` are stored and published; nothing consumes them yet.

## Consequences

- Banking, fleet and operations react to research through one event; none calls research-service.
- A player's unlocks and discounts are eventually consistent: a research done a moment ago may not
  yet unlock its model or discount (seconds, the relay plus the consumer).
- The tree is changed by a new migration, never by code; the seed test catches drift from the brief.
- Research durations run in real time; game speed does not change them.
