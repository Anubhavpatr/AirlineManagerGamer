# Decisions log: Agent 3 (frontend, branch feat/fleet-ui)

Choices made under the standing approval ("take the recommended option, log it"). Each entry:
question, options, chosen, why. The resulting design is in ADR 0013.

## 1. Reusing the network slice for active routes

- **Question:** The task says to reuse the network slice's hooks for ACTIVE routes without
  duplicating its API client. `useNetwork` also opens, closes and polls routes.
- **Options:** (a) a small `useActiveRoutes` in the fleet slice that calls `listRoutes` from
  `features/network/api`; (b) call `useNetwork` from the fleet page; (c) a fleet copy of the routes
  client.
- **Chosen:** (a).
- **Why:** It reuses the network API client as required, and avoids `useNetwork`'s side effects
  (polling pending routes, close bookkeeping) on a page that only needs a list. (c) is forbidden.

## 2. Slider behaviour for the cabin rule

- **Options:** (a) fixed scale per class, clamp each change to the room left; (b) the slider's
  `max` follows the room left (scale jumps as other sliders move); (c) free sliders plus an error.
- **Chosen:** (a), plus a "Fill the rest with Economy" button and an all-Economy start.
- **Why:** The layout can never break the rule, the thumbs do not jump, and the space left is
  always visible. The server stays authoritative (`fleet.invalid_cabin` shown under the sliders).

## 3. Where buy, assign and cabin forms appear

- **Options:** (a) modal dialogs; (b) inline panels in each card.
- **Chosen:** (a), a small accessible `Dialog` in the fleet slice (focus in and back, Tab trap, Esc).
- **Why:** The task names an "Assign / Reassign dialog"; the sliders need room. `<dialog>` with
  `showModal` is not implemented by jsdom, so a `role="dialog"` div is used. It stays in the fleet
  slice until a second feature needs it (then move it to `shared/ui`).

## 4. Rotations cap for the assign dialog

- **Options:** (a) load `GET /api/fleet/models?routeId=` for the route picked in the dialog and use
  that model's `maxWeeklyRotations`; (b) compute the cap in the browser from distance and speed.
- **Chosen:** (a), with a second `useCatalogue` that loads only while the dialog is open.
- **Why:** The server owns the formula (brief: round trip `2 × (d / v + 1)`, 168 h). Computing it
  client-side could drift from fleet-service.

## 5. Disabling Check A / D below 10 % wear

- **Options:** (a) keep the buttons enabled and show `fleet.check_not_needed` in words; (b) disable
  below 10 % on the client.
- **Chosen:** (a).
- **Why:** The 10 % threshold is in the brief but not in the frozen contract, and wear is derived on
  the server at read time. Disabling on a guessed threshold could block a valid check. Buttons are
  disabled only while a check is pending (as the task asks) or a command is in flight.

## 6. Disabling Assign at high wear

- **Options:** (a) disable with "Too worn to fly" at `wearPercent >= 80`; (b) always allow and let
  the server answer `fleet.aircraft_worn_out`.
- **Chosen:** (a), with the message linked by `aria-describedby`; the server code is still mapped.
- **Why:** The 80 % limit is what the brief names for `fleet.aircraft_worn_out`, and wear only grows
  between reads, so a shown value ≥ 80 % cannot be assignable. One constant (`WEAR_NO_TAKEOFF`).

## 7. Home fleet count presentation

- **Options:** (a) a caption under the label ("3 · 1 idle") with a full accessible name;
  (b) the red notification badge with the aircraft count; (c) badge with unassigned count.
- **Chosen:** (a). `IconLink` gained optional `caption`/`description` props.
- **Why:** The red badge means "something to do" elsewhere in the dock (tasks, lottery); a count of
  aircraft is information, not a notification. Shown only when `fleet` is not null.

## 8. `fleet` field optional in `HomeDashboardV1`

- **Options:** (a) `fleet?: HomeFleet | null`; (b) `fleet: HomeFleet | null`.
- **Chosen:** (a).
- **Why:** Until Agent 2's home-view change is deployed the field is absent; treating absent as null
  keeps Home working either way. Existing fixtures stay valid.

## 9. Waiting on Home after a fleet change

- **Options:** (a) none, plain Back to Home link; (b) hand an expectation to Home like ADR 0010.
- **Chosen:** (a).
- **Why:** A count that lags < 1 s is harmless and not worth extra reload rounds; the task did not
  ask for it.

## 10. Test fixtures

- **Chosen:** `features/fleet/testing/fixtures.ts`, imported only by tests (the bundler drops it).
- **Why:** Importing fixtures from a `*.test.ts` file would run that file's tests twice.

## 11. Visual check in a browser

- **Question:** Run the app in a browser to look at the page?
- **Chosen:** Not done. No fleet backend exists yet on this branch, and port 8080 may be in use by
  other agents' stacks; starting a mock server there could disturb them.
- **Why:** Safest option. Behaviour is covered by Testing Library tests; the integrator should look
  at `/fleet` at desktop and mobile width during the smoke test.
