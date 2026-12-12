# ADR 0022: Frontend delivery countdown, sell dialog and weekly calendar

- Status: accepted
- Date: 2026-12-12
- Builds on: ADR 0013 (frontend fleet), ADR 0010 (polling rule), the round 6 brief
  (`docs/next/round-6-brief.md`, sections A to D). Backend: ADR 0020 (delivery, sale, Home
  `onOrder`), ADR 0021 (weekly schedule).
- Decision log: `docs/decisions/agent-calendarui.md`.

## Purpose

Round 6 makes a fleet something the player plans: an order arrives after a real-time delay, an
aircraft can be sold for a value that falls with age and wear, and each assigned aircraft has a
weekly calendar of departures with a utilisation figure. This ADR covers the web app's side. It was
built against the frozen API shapes while fleet-service and home-view were being changed, with the
api module mocked in tests.

## Decisions

1. **Contract in `fleetApi.ts`, additive fields optional.**
   - `AircraftStatus` gains `IN_DELIVERY` and `SOLD`.
   - `Aircraft` gains `deliveryDueAt`, `departures` (integers 0..10,079), `roundTripMinutes`
     (positive) and `utilisation` (a fraction 0..1). Each is `.nullable().optional()`, so the
     app runs against a backend that does not send them yet.
   - New: `SaleQuoteSchema { value, partsValue, ageBand, wear }`, `SaleAcceptedSchema { aircraftId,
     value, requestId }`, `getSaleQuote`, `sellAircraft(id, minValue)`, `setSchedule(id,
     { routeId, departures })`. The schedule PUT is parsed as an `Aircraft`, like the other PUTs.
   - `FLEET_ERRORS` and `messages.ts` gain `fleet.aircraft_assigned`, `fleet.sale_value_changed`,
     `fleet.schedule_overlap` and `fleet.invalid_schedule`. A test checks all 15 codes.
   - Home: `HomeFleetSchema.onOrder` is optional and non-negative.
2. **Keys.** `fleetKeys.aircraft.delivery(id)` is the delivery poll, apart from the payment poll's
   `detail(id)`, so two polls never share a query. `schedule(id)` is the calendar's read and
   `saleQuote(id)` is the quote.
3. **Delivery: a local countdown, then a poll.**
   - `DeliveryCountdown` ticks with `useNow(1 s)`. Only that element re-renders, and nothing is read
     during the countdown.
   - The pure `countdownText` gives "Arrives in 9:58" or "1:02:05", then "Arriving now…". The
     accessible name is in words.
   - `useFleet` re-renders once when the next aircraft falls due (`useWakeAt`, a one-shot timer).
     From then on that aircraft is polled with `usePollUntilSettled` under `DELIVERY_POLL` (every
     3 s, give up after 2 min, then "Still arriving" with Check again). The stop condition is
     `status !== IN_DELIVERY`. On that read, the list is updated and Home is invalidated.
   - An aircraft without `deliveryDueAt` is polled at once. An order that is paid passes from the
     payment poll (settled once it is no longer waiting for payment) to the delivery poll.
4. **Actions while in delivery.** The card shows the price, the countdown and the action row with
   Assign, Reconfigure cabin, Check A/D and Sell all disabled. Each is linked by `aria-describedby`
   to "On its way to your hub: actions unlock once it is delivered."
5. **Sell dialog.**
   - Sell is disabled with a reason when the aircraft is assigned or a check waits for payment.
   - `SellForm` shows the quote (value, parts value as the floor, age band in words, wear) and one
     button, "Sell for N cash", which sends `minValue = quote.value`.
   - The quote is re-read on every opening (`STALE_TIME.live`), and the button is disabled while
     that read runs.
   - On `fleet.sale_value_changed` the page re-quotes and says "The sale value changed from A to B
     cash. Confirm again to sell for the new value". The button then names B.
   - On success the aircraft leaves the list at once, its quote and calendar queries are removed,
     Home is invalidated, and a page notice confirms the sale. Other codes are shown in the dialog.
   - `SOLD` aircraft are filtered out of the list, polled reads and cache writes.
6. **Calendar.**
   - A Schedule button on assigned, in-service aircraft opens `ScheduleEditor` in a wide `Dialog`.
     It reads `GET /aircraft/{id}` to get departures and `roundTripMinutes`.
   - Without `departures`, the editor starts from the server's back-to-back placement. Without
     `roundTripMinutes` (an older backend) it explains that the calendar is not available yet.
   - Unassigned aircraft have no calendar: the round trip depends on the route, and the client does
     not compute it (ADR 0013, decision 4). They are assigned first.
   - The rules are pure functions in `model/schedule.ts`, unit-tested:
     - `snapToSlot`: 15 minutes, modulo the week.
     - `blocksOverlap` and `overlapping`: modulo 10,080, so a Sunday block that runs into Monday
       counts.
     - `addDeparture`: refuses an overlap and names the clash.
     - `fillWeek`: `floor(10,080 / roundTrip)` blocks back to back from Monday 00:00, the same
       placement as the server's back-fill.
     - `utilisation`, `utilisationPercent` (rounded down) and `utilisationLevel`: green at 90 % or
       more.
     - `blockSegments`: one segment per day, so a wrapping block is drawn on Sunday and Monday.
   - The component only draws these rules and keeps a draft until it is saved.
   - Layout: 7 labelled day groups × 24 hour buttons.
     - A pointer click adds at the quarter of the hour it hit.
     - Enter or Space adds at the full hour.
     - The grid is one tab stop (roving `tabIndex`, arrow keys, Home and End).
     - Blocks are buttons named "Remove departure Monday 06:15 to Monday 16:45". Only a block's
       first segment is a tab stop.
     - A day and time form adds a precise departure.
   - Feedback goes to a `role="status"` line.
   - Overlaps already in the draft (for example from the server) are marked red with an alert, but
     do not block saving: the server is the authority and its `fleet.schedule_overlap` is shown.
   - An empty week cannot be saved; the button gives the reason.
   - Save calls `useFleet.schedule`, a mutation on the shared command key. It writes the answer into
     the list and the calendar's cache and invalidates Home.
7. **Utilisation.** `UtilisationMeter` is a `role="meter"` bar with a marker at 90 %. It is green
   (`--good`) at 90 % or more and amber (`--low`) below, with the words "Meets / Below the 90 %
   target". It is shown in the calendar and, when the API sends `utilisation`, on the card.
8. **Home.** The Fleet caption becomes "3 · 1 idle · 2 on order" and the accessible name ", 2 on
   order". The on-order part is left out at 0 or when absent.
9. **Polling hook fix.** `usePollUntilSettled` re-renders once at the next deadline. Before this, a
   read ending just before the deadline could leave the card waiting forever instead of showing
   "still processing" (decision log 15). A fake-timer regression test covers it.

## Consequences

- When ADR 0020 or ADR 0021 change a shape, update `fleetApi.ts`, the schema tests and
  `messages.ts` together.
- The calendar needs `roundTripMinutes` from `GET /aircraft/{id}`. Until fleet-service sends it, the
  Schedule dialog shows "not available yet", and assignment by weekly rotations keeps working.
- The client's overlap check and fill placement copy the brief's rules. If the server's rules change
  (for example a minimum turnaround), `schedule.ts` must change too. The server stays the authority.
- `DELIVERY_POLL` assumes the delivery job runs about every 15 s. If the interval grows a lot,
  raise the 2-minute give-up.
- Skipping a delivery with premium currency and player-to-player auctions are out of scope (brief).
