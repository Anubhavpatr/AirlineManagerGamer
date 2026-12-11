# Decisions log: Agent 3 (frontend, branch feat/network-ui)

Choices made under the standing approval ("take the recommended option, log it"). Each entry:
question, options, chosen, why. The resulting design is in ADR 0010.

## 1. Where the world (airport) API client lives

- **Options:** (a) `features/network/api/worldApi.ts`; (b) a new `features/world` slice;
  (c) `shared/api`.
- **Chosen:** (a), as the task specifies.
- **Why:** Only Network uses airports today. Moving it to its own slice is cheap once a second
  feature (hubs, fleet) needs it. `shared/` must not know feature contracts.

## 2. Polling interval and give-up time

- **Options:** (a) 1.5 s interval, 30 s give-up, then "Still processing" with Check again;
  (b) back-off from 1 s to 5 s; (c) poll until settled with no limit.
- **Chosen:** (a).
- **Why:** Inside the requested 1–2 s, and the saga normally settles in well under a second.
  An unbounded loop would hammer the server for the 10 minutes before the server-side timeout.
  Check again restarts polling for that route only.

## 3. Pending routes found on load

- **Options:** (a) poll them like newly opened ones; (b) show them as pending without polling.
- **Chosen:** (a).
- **Why:** After a reload mid-saga, the player still sees the route settle without doing anything.

## 4. Showing a cost before submitting

- **Options:** (a) show the cost only from the server's answers (202 and list); (b) compute an
  estimate client-side from the distance.
- **Chosen:** (a).
- **Why:** The task forbids pricing in the browser, and the contract has no quote endpoint.
  Contract question raised in the final report.

## 5. Preventing the same airport twice

- **Options:** (a) show the other side's airport as a disabled option with "already the origin",
  plus form validation; (b) hide it from the list; (c) validate only on submit.
- **Chosen:** (a).
- **Why:** Hiding it makes a search for that airport look broken ("No airport matches"). A
  disabled option explains itself. Validation and the server's `network.same_airport` stay as
  backstops.

## 6. Airport picker interaction

- **Options:** (a) ARIA 1.2 combobox with a listbox, ↑/↓/Enter/Esc; (b) `<input list>` with a
  `<datalist>`; (c) a `<select>` of every airport.
- **Chosen:** (a).
- **Why:** `datalist` cannot show name + city + IATA reliably across browsers and cannot disable
  an option; a `<select>` of every airport does not scale and has no search. (a) is the pattern
  screen readers know. Minimum 2 characters, 250 ms debounce.

## 7. Close confirmation

- **Options:** (a) inline two-step confirm ("Yes, close it" / "Keep route"); (b)
  `window.confirm`; (c) no confirmation.
- **Chosen:** (a).
- **Why:** Closing is irreversible and refunds nothing (brief: no refunds in 5b). Inline keeps
  focus on the card, is styleable and testable; `window.confirm` blocks and cannot be styled.

## 8. Fresh Home after opening or closing a route

- **Options:** (a) hand the visit's changes to Home through `App` navigation state; Home reuses
  `loadWhenReady` with an `isFresh` predicate until the read model shows them; (b) optimistic
  overlay of routes onto the dashboard; (c) always reload Home a few times.
- **Chosen:** (a).
- **Why:** The task says to reuse the existing retry hook rather than fake data. An overlay (b)
  would need coordinates the network list does not return. (c) wastes requests when nothing
  changed. (a) mirrors ADR 0007's profile hand-off, keeps features independent (the
  `RouteChanges` → `RouteExpectation` mapping is in `App`) and stops as soon as the data is fresh
  (10 × 300 ms at most).

## 9. Network entry on Home

- **Options:** (a) a new `shared/ui/IconLink` (a real `<a>`) styled like `IconButton`;
  (b) `IconButton` with `onClick={navigate}`.
- **Chosen:** (a).
- **Why:** Navigation should be a link (opens in a new tab, announced as a link). Placed first in
  the dock because it is the only live entry.

## 10. Globe with routes on the far side

- **Options:** (a) turn the globe to face the network's mean direction and clip arcs at the
  horizon; (b) keep the fixed view and skip hidden routes (previous behaviour); (c) switch to a
  flat map.
- **Chosen:** (a).
- **Why:** (b) silently dropped routes. A flat map is a redesign. With (a) most networks are fully
  in view, and the rest still show an arc to the edge. Centre latitude is capped at ±55° so the
  graticule never turns into a pole star.
