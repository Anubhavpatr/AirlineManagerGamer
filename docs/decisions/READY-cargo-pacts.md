# READY: cargo's consumer pacts (round 13, cargo agent)

Branch `feature/cargo`. The upstream agent can merge it now and write the provider methods. Files in `contracts/pacts`,
written by `./gradlew :services:cargo-service:pactConsumerTests`:

| File | Descriptions | Provider side |
|---|---|---|
| `cargo-service-fleet-service.json` | `fleet.AircraftAssigned v1: freighter` | **new method, upstream agent** |
| | `fleet.AircraftUnassigned v1` | exists |
| `cargo-service-research-service.json` | `research.ResearchCompleted v1: cargo unlocked`, `research.ResearchCompleted v1: cargo service unlock` | **new methods, upstream agent** |
| `cargo-service-network-service.json` | `network.RouteOpened v1: with market sizes`, `network.RouteOpened v1: without market sizes`, `network.RouteClosed v1` | exists |
| `cargo-service-world-service.json` | `world.GameWorldStarted v1` | exists |
| `cargo-service-wallet-service.json` | `wallet.WalletCredited v1`, `wallet.WalletDebited v1`, `wallet.WalletDebitRejected v1` | exists |

## What cargo reads (payload examples)

`fleet.AircraftAssigned v1: freighter` on `fleet.aircraft.events.v1`. `cargoTonnes` must be at least 1:

```json
{ "aircraftId": "dddddddd-eeee-ffff-0000-111111111111", "playerId": "cccccccc-dddd-eeee-ffff-000000000000",
  "routeId": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", "cargoTonnes": 60, "roundTripMinutes": 1020, "departures": [480] }
```

`fleet.AircraftUnassigned v1`: `{ "aircraftId": "dddddddd-eeee-ffff-0000-111111111111" }`.

`research.ResearchCompleted v1: cargo unlocked` on `research.research.events.v1`. Every effect of the example event must
have kind `CARGO_UNLOCKED`:

```json
{ "playerId": "11111111-2222-3333-4444-555555555555", "researchId": "GEN-CARGO-1",
  "completedAt": "2026-12-14T10:00:00Z", "effects": [ { "kind": "CARGO_UNLOCKED" } ] }
```

`research.ResearchCompleted v1: cargo service unlock`. Every effect must have kind `CARGO_SERVICE_UNLOCK` and a `ref`
`<SERVICE_ID>:PREMIUM` or `<SERVICE_ID>:BUDGET`; the real event's two effects both match:

```json
{ "playerId": "11111111-2222-3333-4444-555555555555", "researchId": "CRG-SVC-PRIORITY_RAMP",
  "completedAt": "2026-12-14T10:00:00Z",
  "effects": [ { "kind": "CARGO_SERVICE_UNLOCK", "ref": "PRIORITY_RAMP:PREMIUM" } ] }
```

## What cargo will produce (for the upstream agent's consumer pacts)

- `cargo.CargoServicesChanged` v1 on `cargo.services.events.v1`, key `playerId`: `playerId` (UUID string),
  `passengerDemandPenaltyBp` (integer 0..400), `changedAt` (ISO instant).
- `wallet.CreditRequested` v1 reason `cargo.revenue` and `wallet.DebitRequested` v1 reason `cargo.loss` on
  `wallet.wallet.commands.v1`, key `playerId`: `requestId`, `playerId`, `currency` `CASH`, `amount` (> 0), `reason`.
