# READY: cargo HTTP API (round 13, cargo agent)

Branch `feature/cargo`, `services/cargo-service` (port 8093, gateway `/api/cargo/**`). Paths, bodies and codes are the
brief's C-e. Below is what the brief leaves open.

## Reads

- `GET /api/cargo`, `GET /api/cargo/services` and `GET /api/cargo/results` work before the unlock too: the routes are
  listed with their reference rates, every setting is 0, the results are empty.
- Everything shown is **in force today**. A change made today shows as `nextRate` or `nextSetting` (with
  `effectiveFrom`, a date `YYYY-MM-DD`); `characteristics`, `points` and `passengerDemandPenaltyBp` move on the next
  game day.
- `rateChangeableAt` and `changeableAt` are game instants, `null` when the change is possible now. They stay set for 24
  game hours, so on the next day they can be set while `nextRate` or `nextSetting` is already `null`.
- `demandPerDay` and `capacityPerDay` are tonnes **per direction**. `demandPerDay` is the demand at the reference rate,
  without `COVERAGE`. `capacityPerDay` counts the freighters assigned now and their departures on today's weekday.
- Only open routes are listed. `gameDay` is `null` until the game clock has started.
- `GET /api/cargo/results?days=` answers the newest `days` settled days. Days the job skipped have no row.

## Writes

- Checked in this order: `cargo.not_unlocked` (whatever the request asks for), then `cargo.route_not_found` or
  `cargo.unknown_service`, then `cargo.rate_out_of_range` or `cargo.invalid_setting`, then `cargo.setting_locked`, then
  the cooldown.
- A closed route, another player's route and a malformed route id are all `cargo.route_not_found`.
- A missing value, a string, a fraction or `null` is `cargo.rate_out_of_range` or `cargo.invalid_setting`. Malformed
  JSON is `request.invalid` 400.
- Sending the newest rate or setting again answers 200 and changes nothing: no cooldown starts.
- A busy database is `system.busy` 503 with `Retry-After`, as everywhere.

## Web provider states

All nine states of C-f are in cargo's `WebHttpPactProviderTest`. They run the real use cases, so a state answers any
request as the service would. Fixed data:

| What | Value |
|---|---|
| Route DXB-LHR | `0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e11`, 5,492 km, demand 140, reference rate 609, one 60 t freighter |
| Rate changed today | to 700 (send another value to get the cooldown) |
| `PRIORITY_RAMP` changed today | to +1 (send 0 or -1 to get the cooldown) |
| Specialised service | `BONDED_WAREHOUSE` +1, in force |
| Settled day, day being paid | 120 t, revenue 73,080, flight costs 16,776, net 56,304 |
| Unpaid day | 0 t, flight costs 16,776, net -16,776 |

The web pact on `feature/cargo-ui` (commit 89a368a, 24 interactions) was verified against these states: all pass.
