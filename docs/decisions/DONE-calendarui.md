# Final report: Agent 3 (round 6 frontend, branch feature/fleet-calendar-ui)

Status: done, **not verified against a running backend**. The backend agents worked in parallel, so
every new call is mocked in the tests. No docker was run.

In `frontend/web`, `npm ci ; npm test ; npm run build` all pass: 46 test files, 382 tests, no
`act` warnings, and the production build is OK. Nothing was pushed, and `main` was not touched. No
backend, migration, gateway, compose or Gradle file was changed. The only docs changed are ADR 0022,
ARCHITECTURE.md section 6 and the two decision files.

## Commits

1. `docs: decision log and plan for the round 6 fleet UI`
2. `feat(web): fleet round 6 api and model (delivery, sale, weekly schedule)`
3. `feat(web): delivery countdown, sell dialog and weekly calendar on the fleet page`
4. `feat(web): show aircraft on order on the Home fleet link`
5. `fix(web): show 'still processing' at the poll deadline even when no read ends after it`
6. `test(web): make real-timer polling tests robust on a loaded machine`
7. `docs: ADR 0022 frontend delivery, sale and calendar; ARCHITECTURE section 6`
8. `docs: final report for the round 6 fleet UI` (this file)

## What changed

**Fleet API (`features/fleet/api/fleetApi.ts`)**
- Statuses `IN_DELIVERY` and `SOLD`.
- Optional fields `deliveryDueAt`, `departures`, `roundTripMinutes` and `utilisation`.
- `SaleQuoteSchema` / `getSaleQuote`, `SaleAcceptedSchema` / `sellAircraft(id, minValue)`, and
  `setSchedule(id, { routeId, departures })`.
- Four new error codes, each with a sentence in `messages.ts`.

**Model (`features/fleet/model/`)**
- Pure functions in `schedule.ts`: snapping, overlap modulo the week, add and remove, fill the week,
  utilisation and its level, day segments for wrap-around blocks, and labels.
- Pure countdown functions in `delivery.ts`.
- Clock hooks in `useClock.ts`: `useNow` ticks the countdown, and `useWakeAt` re-renders once when
  a delivery falls due.
- `useFleet` hides SOLD aircraft and polls deliveries once they are due (`DELIVERY_POLL`: every
  3 s, give up after 2 min). It also has `sell` and `schedule` commands, which invalidate the fleet
  list and Home.
- Two new read hooks: `useSaleQuote` and `useAircraftSchedule`.
- New keys under `fleetKeys.aircraft`: `delivery`, `schedule` and `saleQuote`.

**UI (`features/fleet/ui/`)**
- `DeliveryCountdown` and `UtilisationMeter` (with a 90 % marker; green at 90 % or more, amber
  below).
- `SellForm`, which re-quotes when the value has changed.
- `ScheduleEditor`, the 7 × 24 calendar:
  - one tab stop, moved with the arrow keys;
  - labelled block buttons;
  - a precise add form;
  - fill the week and clear;
  - overlap feedback;
  - server errors mapped to messages.
- `FleetList`:
  - IN_DELIVERY cards show a countdown;
  - every action on them is disabled with a reason;
  - "Still arriving" appears with Check again;
  - new Sell and Schedule buttons;
  - utilisation on the card.
- `FleetPage` wires the sell and schedule dialogs. `Dialog` has a `wide` option. New styles are in
  `app/styles.css`, using the existing palette.

**Home**
- `HomeFleetSchema.onOrder` is optional.
- The Fleet caption reads "3 · 1 idle · 2 on order". The on-order part is hidden when it is 0 or
  missing.

**Shared**
- Bug fix in `usePollUntilSettled`: a one-shot re-render at the poll deadline, so "still processing"
  always shows. Before, a read that ended just before the deadline could leave a spinner forever.
  The decision log (15) has the details, and a regression test fails without the fix.

**Tests (new or extended)**
- Schemas: a valid and an invalid sample for each new response, plus a round 5 aircraft without the
  new fields.
- API calls for sale-quote, sale (including a 409) and schedule.
- `schedule.ts`: snapping, overlap, wrap-around, add, remove, fill, utilisation and its colour,
  segments and words.
- Countdown text and clock hooks with fake timers.
- `useFleet` with fake timers:
  - no reads during the countdown;
  - a poll once the aircraft is due;
  - the stop at IN_SERVICE and the Home invalidation;
  - the give-up and recheck;
  - the hand-off from the payment poll;
  - SOLD hidden;
  - sell and schedule mutations with their invalidation.
- Page:
  - an IN_DELIVERY card with disabled actions and their reasons;
  - delivery shown, and "still arriving";
  - the sell flow with re-quote, the assigned block and other rejections;
  - the calendar: open, fill, save and card update, server overlap, back-to-back fallback,
    "not available", and no calendar when unassigned.
- `ScheduleEditor`: add, remove, overlap feedback, pointer snapping, the precise form, wrap-around
  drawn on both ends, fill, empty or unchanged save, server error, and keyboard roving.
- `UtilisationMeter` colours.
- Home: on-order caption and its schema.
- Some existing real-timer tests were made robust on a loaded machine (decision log 16). This
  includes the retired network `NewRouteForm` test, which failed for the same reason during this
  round.

## What depends on backend fields (ADR 0020 / 0021)

| Frontend feature | Needs from the backend | Without it |
|---|---|---|
| Countdown | `status: IN_DELIVERY`, `deliveryDueAt` | No due time: "On its way to your hub…" and the aircraft is polled at once |
| Delivery poll | the delivery job flipping to `IN_SERVICE` (every ~15 s) | "Still arriving" after 2 min, with Check again |
| Sell | `GET …/sale-quote`, `POST …/sale` (202 `{ aircraftId, value, requestId }`), 409 `fleet.sale_value_changed` | the quote errors and is shown in the dialog |
| Calendar | `GET /aircraft/{id}` with `roundTripMinutes` (and `departures`); `PUT …/schedule` answering the updated **Aircraft** (assumed, decision 3) | no `roundTripMinutes`: "not available yet"; no `departures`: back to back from `weeklyRotations` |
| Utilisation on the card | `utilisation` as a **fraction 0..1** (decision 2) | not shown |
| Home on order | `fleet.onOrder` in `GET /api/home/me` | treated as 0 (hidden) |
| SOLD hidden | the list already leaves SOLD out (brief B) | also filtered on the client |

Contract questions for Agents 1 and 2:

1. Is the schedule PUT's body the `Aircraft`?
2. Is `utilisation` a fraction?
3. Does `GET /aircraft` (the list) include `departures`, `roundTripMinutes` and `utilisation`? The
   card shows utilisation only if the list carries it; the calendar reads the single aircraft
   anyway.

## Not done, and why

- **Calendar for an unassigned aircraft (assign by schedule in one step).** `roundTripMinutes`
  depends on the route, and the client does not compute it (ADR 0013). The player assigns first,
  which places the blocks back to back, then edits the week. The brief's e2e "assign by schedule"
  works at the API level.
- **Skipping delivery with premium currency, auctions, leasing.** Out of scope in the brief.
- **Checks against the real backend and a browser run.** The backend was not available, and the
  rules said not to run docker. A manual look in a browser was not done either, so the calendar's
  look at 760 px and below has only been checked as CSS, not on screen.
- **`npm audit` warnings** from `npm ci` were left alone: they are in dev dependencies, and changing
  versions is outside this task.
