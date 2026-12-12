# Decisions log: Agent 3 (frontend, round 6, branch feature/fleet-calendar-ui)

Choices made under the standing approval ("take the recommended option, log it"). Each entry:
question, options, chosen, why. The resulting design is in ADR 0022. The contract is
`docs/next/round-6-brief.md` (sections A to D); the backend is built in parallel and was not
available, so every new call is mocked in tests.

## 0. Plan

1. `fleetApi.ts`: extend `AircraftSchema` (status `IN_DELIVERY`, `SOLD`; optional `deliveryDueAt`,
   `departures`, `roundTripMinutes`, `utilisation`), add `SaleQuoteSchema`, `SaleAcceptedSchema`,
   `getSaleQuote`, `sellAircraft`, `setSchedule`, and the four new error codes. Types by `z.infer`.
2. `model/schedule.ts` (pure): week constants, 15-minute snapping, circular overlap, add / remove,
   fill the week, utilisation and its level, block segments per day (wrap-around), labels.
3. `model/delivery.ts` (pure) + `model/useClock.ts` (small hooks): countdown text, "due reached",
   a ticking `useNow` for the countdown and a one-shot `useWakeAt` for the poll trigger.
4. `useFleet`: SOLD hidden, a second `usePollUntilSettled` for deliveries, `sell` and `schedule`
   commands (shared busy key, invalidate fleet + home). `useSaleQuote`, `useAircraftSchedule`.
5. UI: countdown + disabled actions with a reason on IN_DELIVERY cards; `SellForm` dialog with
   re-quote; `ScheduleEditor` calendar dialog; Home fleet caption with `onOrder`.
6. Tests for all of the above (schemas valid/invalid, fake-timer countdown and poll stop, sell
   re-quote, calendar add/remove/fill/overlap/wrap, utilisation colour, Home onOrder).
7. ARCHITECTURE.md section 6 and ADR 0022; `DONE-calendarui.md` last.

## 1. New response fields: optional or required

- **Question:** The brief calls `fleet.onOrder`, `deliveryDueAt`, `departures`, `roundTripMinutes`
  and `utilisation` additive, but the backend may lag behind this branch.
- **Options:** (a) `.nullable().optional()` on every new field; (b) required fields.
- **Chosen:** (a). New statuses (`IN_DELIVERY`, `SOLD`) are added to the enum (an enum cannot be
  "optional"; an older backend simply never sends them).
- **Why:** The app keeps working against a round 5 backend; the zod rule in ARCHITECTURE section 6
  already says additive fields are `.optional()`.

## 2. Utilisation: fraction or percentage

- **Options:** (a) the API's `utilisation` is a fraction 0..1 (brief: `rotations × roundTrip /
  10,080`, "shown as a percentage"); (b) a percentage 0..100.
- **Chosen:** (a). The calendar computes the same figure from its draft (it must, while editing),
  so the server's value is only used for the card when present.
- **Why:** That is the formula in the brief, literally. Shown as `floor(u × 100)` so the number on
  screen never reads "90 %" while the colour says amber.

## 3. Response of `PUT …/schedule`

- **Question:** The brief does not name the response body of the schedule PUT.
- **Options:** (a) the updated `Aircraft`, like `PUT …/assignment` and `PUT …/cabin`; (b) 204 and
  re-read.
- **Chosen:** (a), parsed with `AircraftSchema`.
- **Why:** Same shape as every other PUT on an aircraft. Listed in DONE as a backend dependency.

## 4. Polling a delivery

- **Question:** Delivery takes 10 to 60 real minutes; the default poll gives up after 30 s.
- **Options:** (a) poll every IN_DELIVERY aircraft for the whole wait with a long timeout; (b) poll
  only once `deliveryDueAt` has passed (a one-shot timer re-renders at that instant), with its own
  tuning `DELIVERY_POLL` = every 3 s, give up after 2 min ("Still arriving", Check again); an
  aircraft without `deliveryDueAt` is polled at once.
- **Chosen:** (b), as a second `usePollUntilSettled` with its own query key
  (`fleetKeys.aircraft.delivery(id)`) so it never shares a query with the payment poll.
- **Why:** No reads during a wait whose end is known; the delivery job runs every 15 s, so 2 min
  covers several job runs. Settled = status is no longer `IN_DELIVERY`; then Home is invalidated.

## 5. The countdown clock

- **Chosen:** `useNow(intervalMs)` (a `setInterval` that only re-renders the countdown element,
  1 s), and a pure `countdownText(dueAt, now)` ("Arrives in 9:58", "1:02:05", "Arriving now…").
- **Why:** "Tick with a small hook, no polling for the clock itself". Only the countdown element
  re-renders each second, not the page.

## 6. Actions while IN_DELIVERY

- **Chosen:** the action row is shown for IN_DELIVERY aircraft with every action (Assign, Reconfigure,
  Check A/D, Sell) disabled and described by "On its way to your hub: actions unlock once it is
  delivered." Schedule is not shown (it needs an assignment).
- **Why:** Brief D asks for "disabled with a clear reason", like the other blocked actions (ADR 0013).

## 7. Sell flow

- **Options:** (a) a dialog that loads `GET sale-quote` (`fleetKeys.aircraft.saleQuote(id)`,
  `staleTime` 0), shows value / parts value / age band / wear, and confirms with
  `minValue = quote.value`; on `fleet.sale_value_changed` it re-reads the quote, says the value
  changed and the button shows the new value; (b) sell directly without a quote.
- **Chosen:** (a). On success the aircraft leaves the list at once, Home is invalidated, a page
  notice says "Sold … for N cash". Sell is blocked with a reason when assigned
  ("Unassign the aircraft before selling it.") or when a check waits for payment.
- **Why:** The brief's compare-and-set: the player never sells below the value they saw.

## 8. SOLD aircraft

- **Chosen:** filtered out client-side as well (list, polled reads, cache writes), although the
  server's list already leaves them out.
- **Why:** A poll or a stale cache could otherwise show a SOLD card.

## 9. Calendar: where and for whom

- **Options:** (a) a "Schedule" button on assigned aircraft opening a wide dialog; (b) an always
  visible calendar on every card; (c) a separate route `/fleet/:id/schedule`.
- **Chosen:** (a), using the existing `Dialog` with an additive `wide` prop. Only assigned aircraft:
  `roundTripMinutes` depends on the route and the brief returns it for the aircraft's route; the
  client does not compute it (ADR 0013 decision: the server owns the formula). An unassigned aircraft
  is assigned first (the Assign dialog, back to back from minute 0), then scheduled. The dialog reads
  the aircraft (`GET /aircraft/{id}`, key `fleetKeys.aircraft.schedule(id)`) for departures and the
  round trip. Without `roundTripMinutes` (older backend) it explains that the calendar is not
  available yet; without `departures` it starts from the back-to-back placement the server uses.
- **Why:** Keeps the page's look (the calendar is the only new element) and avoids a client copy of
  the round-trip formula.

## 10. Calendar interaction and snapping

- **Chosen:** 7 day columns × 24 hour cells. Each hour cell is a button; a pointer click adds a
  departure at the clicked quarter (offset in the cell snapped to 15 min), Enter/Space adds at the
  full hour. One tab stop for the grid (roving tabindex, arrow keys move between cells); blocks are
  their own buttons ("Remove departure Monday 06:15 to 16:45"). A small form (day + time, step 15
  min) adds a departure precisely. Snapping is `round(m / 15) × 15` modulo the week.
- **Why:** Keyboard and screen-reader users get real buttons with labels; the grid does not become
  168 tab stops.

## 11. Overlap: block or warn

- **Chosen:** an add that would overlap is refused in the editor with a message naming the clash
  (feedback); overlaps already present (e.g. from the server) are highlighted with a warning, but
  saving is not blocked: the server answers `fleet.schedule_overlap` and the message is shown.
  An empty week cannot be saved (`fleet.invalid_schedule` rule mirrored, button disabled with a
  reason).
- **Why:** Brief C/D: client check for feedback only, the server is the authority.

## 12. Fill the week

- **Options:** (a) back to back from Monday 00:00, `floor(10,080 / roundTrip)` blocks at exact
  multiples of the round trip (same as the server's back-fill and the assignment endpoint); (b) each
  start rounded up to 15 minutes.
- **Chosen:** (a). It replaces the draft.
- **Why:** (b) can lose a whole rotation; (a) matches what the server does, so the result is
  identical to a fresh assignment. The API accepts any minute.

## 13. Utilisation colour

- **Chosen:** `role="meter"` bar with a 90 % marker line; class `--good` (green) at 90 % or more,
  `--low` (amber) below, plus the words "Meets the 90 % target" / "Below the 90 % target" so colour
  is not the only signal.

## 14. Home on order

- **Chosen:** `HomeFleetSchema.onOrder` optional; the Fleet caption gets " · N on order" and the
  accessible name ", N on order" only when N > 0.

## 15. A missed "still processing" in `usePollUntilSettled` (found while testing)

- **Finding:** with real timers the give-up could be lost: a read ending just before the deadline
  renders "not slow yet"; the `useQueries` options effect then re-evaluates `refetchInterval` just
  after the deadline and stops the interval; no read follows, nothing renders, and "Still
  processing" never appears. Reproduced in about one run in three of the existing fleet "gives up"
  test, more often under load (the round 6 page renders more).
- **Options:** (a) a one-shot timer in the hook that re-renders at the next deadline; (b) longer
  timeouts in the tests only; (c) leave it.
- **Chosen:** (a), with a fake-timer regression test that fails without it. It is a timer that
  re-checks the give-up, not a poll: nothing is read.
- **Why:** It is a real bug players would hit (a spinner forever instead of "Check again"), in the one
  shared polling rule, which this round relies on for deliveries.

## 16. Test timing on a loaded machine

- **Finding:** page tests poll with real timers (20 ms reads, 200 ms timeout). With other agents'
  builds running, a 200 ms timeout can expire before the second read, and two 20 ms reads can finish
  before a test checks the pending state in between.
- **Chosen:** in the fleet page tests and the retired `NewRouteForm` test (the network test that
  failed this way), a long poll timeout except in the tests that test the give-up, 250 ms reads where
  a test checks a pending state, and longer `waitFor` timeouts. Test-only changes; the production
  tuning is unchanged.
