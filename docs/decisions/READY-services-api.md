# READY: services API (round 11, services agent)

Branch `feature/services`. The operations endpoints of brief S-d exist; the frontend agent can merge this
branch and run `npm run test:pact` against `WebHttpPactProviderTest`.

## Endpoints (operations-service, through the gateway's existing `/api/operations/**` route; JWT required)

### `GET /api/operations/services`

```json
{
  "gameDay": "2026-12-14",
  "services": [
    { "serviceId": "DESKS", "group": "GROUND", "setting": 0, "nextSetting": null, "effectiveFrom": null,
      "changeableAt": null, "budgetUnlocked": false, "premiumUnlocked": false },
    "... all twelve, in catalogue order: DESKS, LOUNGES, BAGGAGE, GATES, SEAT_PITCH, CATERING, ENTERTAINMENT,
         CREW_RATIO, STOPOVERS, RAIL_LINKS, CLUB, SAFETY_AUDITS"
  ],
  "points": { "VALUE_FOR_MONEY": 0, "COMFORT": 0, "RELIABILITY": 0, "ONBOARD_EXPERIENCE": 0, "EXTRAS": 0, "SAFETY": 0 },
  "costPerPassenger": 0
}
```

- `setting`: today's (−2..2); `nextSetting` / `effectiveFrom` (ISO date, the next game day): the pending
  change, both `null` when none; `changeableAt`: ISO instant (game time) from which the service can change
  again, `null` when it can now (it can be set while nothing is pending: it is measured from the last change).
- `points` (all six keys, signed integers) and `costPerPassenger` (integer CASH, may be negative) are for
  **today's** settings. `gameDay` is `null` before the world clock starts.

### `GET /api/operations/services/catalogue`

```json
[ { "serviceId": "DESKS", "group": "GROUND", "mainCharacteristic": "RELIABILITY", "mainPerStep": 12,
    "counterCharacteristic": "VALUE_FOR_MONEY", "counterPerStep": 6, "costPerStep": 1 }, "... twelve rows" ]
```

Static (the table of brief S-a), catalogue order.

### `PUT /api/operations/services/{serviceId}` body `{ "setting": 1 }`

- `200` with the `GET /api/operations/services` body (the change shows as `nextSetting`).
- Errors (ProblemDetail, the code in `code`), checked in this order:
  - `404 operations.unknown_service`: `serviceId` not one of the twelve (exact, upper case);
  - `400 operations.invalid_setting`: `setting` missing, not a JSON integer (`"1"`, `1.5`, `null`) or not in −2..2;
    a body that is not JSON at all stays `400 request.invalid` (existing handler);
  - `409 operations.setting_locked`: ±2 without the matching research (`SRV-<ID>-PREMIUM` / `-BUDGET`);
  - `409 operations.service_change_cooldown`: changed less than one game day ago; the ProblemDetail carries
    `changeableAt` (ISO instant), like `operations.spending_change_cooldown`.

### `GET /api/operations/characteristics` (additive)

New top-level `services`: `{ "VALUE_FOR_MONEY": -42, "COMFORT": 14, "RELIABILITY": 0, "ONBOARD_EXPERIENCE": 0,
"EXTRAS": 0, "SAFETY": 0 }`, the points from today's service settings per characteristic (all six keys,
signed integers). Read it `.optional()`. The same body is returned by `PUT /api/operations/spending`.

## Provider states in `WebHttpPactProviderTest` (exact strings, player `11111111-2222-4333-8444-555555555555`)

| State | Stubbed |
|---|---|
| `player 11111111-2222-4333-8444-555555555555 is logged in and has default services` | `GET` all twelve at 0, nothing pending, nothing unlocked, `gameDay` `2026-12-14` (Fixtures `MONDAY`); `PUT` of any service with −1..1 → 200 with that service's `nextSetting`, `effectiveFrom` `2026-12-15`, `changeableAt` `2026-12-15T10:00:00Z`; ±2 → 409 `operations.setting_locked` |
| `… and has services with a pending change` | `SEAT_PITCH` at −1 today (so `points` and `costPerPassenger` are non-zero: `COMFORT` −16, `VALUE_FOR_MONEY` +8, `costPerPassenger` −2); `LOUNGES` `nextSetting` 1, `effectiveFrom` `2026-12-15`, `changeableAt` `2026-12-15T10:00:00Z` |
| `… and has the LOUNGES premium setting unlocked` | as default with `LOUNGES` `premiumUnlocked: true`; `PUT LOUNGES {setting: 2}` → 200 with `nextSetting` 2 |
| `… and changed LOUNGES today` | as the pending state's `LOUNGES` (nextSetting 1, `changeableAt`), all others 0; `PUT LOUNGES` any setting → 409 `operations.service_change_cooldown` with `changeableAt` `2026-12-15T10:00:00Z` |

`GET /api/operations/services/catalogue` and the `unknown_service` / `invalid_setting` errors need no stub
(any state works). The existing characteristics states now also return `services` (all 0).
