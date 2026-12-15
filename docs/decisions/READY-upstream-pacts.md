# READY: upstream consumer pacts (round 13, Part 2, U-g)

On branch `feature/cargo-upstream`. The generated files are committed in `contracts/pacts`. Merge this branch and
write the provider methods; the descriptions are exact.

| Consumer ← provider | Description | File | Provider method by |
|---|---|---|---|
| operations ← cargo | `cargo.CargoServicesChanged v1` | `operations-service-cargo-service.json` | cargo agent |
| wallet ← cargo | `wallet.CreditRequested v1: cargo.revenue in CASH` | `wallet-service-cargo-service.json` | cargo agent |
| wallet ← cargo | `wallet.DebitRequested v1: cargo.loss in CASH` | `wallet-service-cargo-service.json` | cargo agent |
| operations ← fleet | `fleet.AircraftAssigned v1: freighter` | `operations-service-fleet-service.json` | this agent |
| staff ← research | `research.ResearchCompleted v1: staff perks` | `staff-service-research-service.json` | this agent |

Every message is the standard envelope (`eventId` uuid, `eventType` and `eventVersion` exact, `aggregateType`,
`aggregateId`, `occurredAt`, `producer` by type) with the topic exact and the Kafka key = `aggregateId`.

## For the cargo agent

`cargo.CargoServicesChanged` v1, topic `cargo.services.events.v1`, key `playerId`:

```json
{ "playerId": "55555555-6666-7777-8888-999999999999", "passengerDemandPenaltyBp": 100,
  "changedAt": "2026-12-14T10:00:00Z" }
```

`passengerDemandPenaltyBp` must be an integer from 0 to 400: operations sends anything else to the DLT. The aggregate
type is matched by type only; the example says `CargoServices`.

`wallet.CreditRequested` v1 (`cargo.revenue`) and `wallet.DebitRequested` v1 (`cargo.loss`), topic
`wallet.wallet.commands.v1`, key `playerId`; `currency` and `reason` are exact, the rest by type:

```json
{ "requestId": "66666666-7777-8888-9999-aaaaaaaaaaaa", "playerId": "55555555-6666-7777-8888-999999999999",
  "currency": "CASH", "amount": 125000, "reason": "cargo.revenue" }
```

## What cargo can expect from fleet and research

`fleet.AircraftAssigned` v1 gains `cargoTonnes` (integer, 0 for a passenger aircraft). `research.ResearchCompleted` v1:

```json
{ "track": "CARGO", "researchId": "CRG-SVC-COLD_CHAIN",
  "effects": [ { "kind": "CARGO_SERVICE_UNLOCK", "ref": "COLD_CHAIN:BUDGET", "value": null },
               { "kind": "CARGO_SERVICE_UNLOCK", "ref": "COLD_CHAIN:PREMIUM", "value": null } ] }
```

`GEN-CARGO-1` is unchanged: one `CARGO_UNLOCKED` effect, no `ref` or `value`.

Provider methods this agent writes after the cargo agent's pacts exist: `research.ResearchCompleted v1: cargo
unlocked`, `research.ResearchCompleted v1: cargo service unlock`, `fleet.AircraftAssigned v1: freighter`,
`fleet.AircraftUnassigned v1`.
