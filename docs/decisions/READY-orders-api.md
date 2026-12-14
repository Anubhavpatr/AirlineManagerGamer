# READY: fleet orders API (round 11, Part 2, ADR 0039)

On branch `feature/fleet-orders`. The frontend agent can merge this branch and write the `web` pact interactions
for these endpoints against the provider states below. All responses are JSON; errors are RFC 9457
`ProblemDetail` with the stable code in `code`. The player comes from the JWT `sub`. Gateway: `/api/fleet/**`
→ fleet-service (port 8087), unchanged. `POST /api/fleet/aircraft` (one aircraft, no discount) is unchanged.

## fleet-service (`AircraftOrderController`, `com.airlinemanager.fleet.adapter.in.web`)

| Method | Path | Body | Result |
|---|---|---|---|
| `GET` | `/api/fleet/orders/quote?modelId=KS-40&quantity=3` | | `200 { modelId, quantity, listPrice, discountBp, unitPrice, total, capBp }` |
| `POST` | `/api/fleet/orders` | `{ "modelId": "KS-40", "economy": 30, "business": 6, "first": 0, "quantity": 3 }` | `202` order body, `status: "PAYMENT_PENDING"`, `created: 0`, `aircraftIds: []` |
| `GET` | `/api/fleet/orders/{orderId}` | | `200` order body |

Quote example (KS-40 list price 1,200,000, three aircraft, base cap):

```json
{ "modelId": "KS-40", "quantity": 3, "listPrice": 1200000, "discountBp": 300, "unitPrice": 1164000,
  "total": 3492000, "capBp": 600 }
```

Order body:

```json
{ "orderId": "uuid", "modelId": "KS-40", "quantity": 3, "unitPrice": 1164000, "discountBp": 300,
  "total": 3492000, "status": "COMPLETED", "created": 3, "aircraftIds": ["uuid", "uuid", "uuid"] }
```

- `status`: `PAYMENT_PENDING` | `PAID` | `COMPLETED` | `REJECTED` | `TIMED_OUT`. `PAID` means paid with aircraft
  still being created (keep polling); `COMPLETED`, `REJECTED`, `TIMED_OUT` are final.
- `aircraftIds`: the aircraft created so far, `created` of them (each then appears in `GET /api/fleet/aircraft`,
  `IN_DELIVERY` first).
- `discountBp = min(capBp, 150 × (quantity − 1))`; `unitPrice = listPrice − floor(listPrice × discountBp / 10000)`;
  `total = quantity × unitPrice`; `capBp` is 600 until research raises it (800 / 1,000 / 1,200).
- `modelId` is case-insensitive (trimmed, upper-cased) as in `POST /api/fleet/aircraft`.

Errors:

| Code | Status | When |
|---|---|---|
| `fleet.invalid_quantity` | 400 | `quantity` missing, not a whole number, or outside 1..10 (quote and POST) |
| `fleet.invalid_cabin` | 400 | the cabin does not fit the model, or a negative / all-zero layout (POST) |
| `fleet.model_not_found` | 404 | unknown, missing or malformed `modelId` (quote and POST) |
| `fleet.model_locked` | 409 | the model is gated by research the player has not done; `unlockResearchId` in the body (quote and POST) |
| `fleet.order_not_found` | 404 | unknown, another player's or malformed `orderId` |
| `request.invalid` | 400 | unreadable JSON body, or `modelId`/`economy`/`business`/`first` missing (POST) |
| `system.busy` | 503 + `Retry-After: 1` | database lock timeout |

Checks run in this order: quantity, model, cabin (POST), research gate.

## Provider states (fleet `WebHttpPactProviderTest`, frozen strings)

`<uuid>` is `11111111-2222-4333-8444-555555555555` (the existing player of this test).

| State | What the provider answers |
|---|---|
| `player <uuid> is logged in and sees the catalogue` | quote for any model/quantity 1..10 (priced from `Fixtures`: `KS-40` list 1,200,000; `NS-260` its fixture price; any other id priced as `KS-40`), base cap 600; POST accepted (`202`, `PAYMENT_PENDING`, `created: 0`, `aircraftIds: []`, order id `0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e66`); `GET /api/fleet/orders/{any id}` → `404 fleet.order_not_found` |
| `… and sees a model locked by research` | quote and POST for any model → `409 fleet.model_locked`, `unlockResearchId: "AIR-<modelId>"` |
| `… and cannot order some aircraft` | quote/POST with quantity outside 1..10 → `400 fleet.invalid_quantity`; POST with a cabin that does not fit (e.g. `economy: 300` on `KS-40`) → `400 fleet.invalid_cabin`; otherwise accepted as above |
| `… and has an order being paid` (new) | `GET /api/fleet/orders/{any id}` → that id, `KS-40`, quantity 3, `discountBp` 300, `unitPrice` 1,164,000, `total` 3,492,000, `PAYMENT_PENDING`, `created: 0`, `aircraftIds: []`; quote and POST accepted as in the catalogue state |
| `… and has a completed order` (new) | `GET /api/fleet/orders/{any id}` → the same order `COMPLETED`, `created: 3`, three `aircraftIds` (v5 UUIDs); quote and POST accepted |

Not in a provider state (use type matchers or leave out): `PAID`, `REJECTED`, `TIMED_OUT` status values (the
same body shape; the frontend's zod enum accepts them).
