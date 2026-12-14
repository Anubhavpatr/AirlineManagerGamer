# ADR 0040: Frontend services page, order quantity and the crisis card

- Status: accepted
- Date: 2026-12-15
- Builds on: ADR 0010 (polling rule), ADR 0013 / 0022 (frontend fleet), ADR 0024 / 0032 (frontend
  operations and characteristics), ADR 0034 (frontend pacts, consumer `web`), ADR 0037 (the staff slice,
  the newest example). The round 11 brief (`docs/next/round-11-brief.md`: "Rules for all new code",
  Part 1 S-a and S-d, the web rows of S-e and F-d, Part 2 F-c, Part 3). Backend: [ADR 0038](0038-services.md) (services,
  services agent) and [ADR 0039](0039-multiple-aircraft-orders.md) (multiple-aircraft orders, fleet agent), written in parallel.
- Decision log: `docs/decisions/agent-servicesui.md`.

## Purpose

Round 11 gives the player twelve passenger services to tune, a discount for buying several aircraft
of one model at once, and advice when the airline loses money. The web app gets `/services`, a
quantity control with the server's quote on the buy form, the services part of each characteristic,
and a crisis card on Home. It was built against the frozen tables of the brief while operations and
fleet were changed; every call is mocked in the unit tests and pinned in the `web` pacts.

## Decisions

1. **A new slice `features/services`, same shape as the others**, although the endpoints are
   operations': `api/servicesApi.ts` (plain exported functions `getServices`, `getServiceCatalogue`,
   `changeService`; `ServicesSchema`, `ServiceCatalogueSchema`, `SERVICES_ERRORS`),
   `model/queryKeys.ts` (`servicesKeys`: `all`, `overview()`, `catalogue()`; `servicesMutations`),
   plain rules in `model/rules.ts`, words in `model/messages.ts`, hooks in `model/useServices.ts`, and
   `ServicesPage` with `ServiceControl`. Dock link "Services", `paths.services = "/services"`. The pact
   interactions still go to `web-operations-service.json`.
2. **Parsing.** `serviceId` and `group` are strings (an unknown service must not fail the screen);
   settings are integers −2..2; `points` and `costPerPassenger` are signed integers; `nextSetting`,
   `effectiveFrom`, `changeableAt` and `gameDay` nullable as S-d says. The characteristics response
   gains `services` (an object keyed by characteristic, each key optional, the block nullable and
   optional). Orders: `OrderQuoteSchema` and `AircraftOrderSchema` with the five status values.
3. **The five-step control is a native radio group per service, with an Apply button.** A `fieldset`
   with the service's name as `legend`; each setting a labelled radio ("+1 Premium") described by its
   effect preview (`aria-describedby`). Keyboard: Tab into the group, arrows choose, Apply sends. ±2
   without the research are disabled radios marked "Locked" with a "Unlock in Research" link. During
   the cooldown the fieldset is disabled and `changeableAt` is shown in game time; one re-render at
   the end of the cooldown (`useWakeAt`, no ticking). The draft starts at the pending setting.
4. **The preview is a plain function of the catalogue entry**: `settingEffect(entry, s)` gives
   `M += s × mainPerStep`, `W −= s × counterPerStep` and `s × costPerStep` cash per passenger, against
   neutral. The catalogue is read once (`staleTime: Infinity`); without it the page still works,
   without previews.
5. **A change** writes the 200 into `servicesKeys.overview()` and invalidates the operations
   characteristics and Home (brief Part 3). A 409 or 404 re-reads the services; the cooldown's
   ProblemDetail `changeableAt` locks the control at once.
6. **Order quantity.** The buy form has "Number of aircraft" (1..10, plain rule `quantityError`).
   Quantity 1 keeps `POST /api/fleet/aircraft` and reads no quote. From 2 the quote is read through
   React Query (`orderKeys.quote(modelId, quantity)`, debounced 300 ms, `STALE_TIME.quote`) and shown
   as discount (bp as a percentage with one decimal), price per aircraft, total and the player's cap;
   the button reads "Order 3 for 3,492,000 cash".
7. **Orders are followed with `usePollUntilSettled`** on `GET /api/fleet/orders/{id}` (`orderKeys.poll`)
   until COMPLETED, REJECTED or TIMED_OUT; PAYMENT_PENDING and PAID keep polling. `usePlaceOrder` posts
   the order; the poll (`useFollowOrder`) runs inside `ui/OrderStatus.tsx`, which the page mounts only
   while an order is followed (an idle Fleet page runs no extra poll). The dialog closes on
   202 and the status line on the Fleet page shows the progress ("paid, 2 of 3 aircraft created"), the
   end state in words, or "Still processing" with Check again. Each read that created aircraft, and
   the settled one, invalidates the fleet list and Home.
8. **`orderKeys` is its own object under the fleet root** (`["fleet", "orders", …]`).
9. **Crisis card.** `shouldShowCrisisCard(home)` is true when `standing.sevenDayAverage` is a number
   below 0. The card (our words) states the average daily loss and gives five tips, each linking to
   Operations, Bank, Staff, Research or Services. It is dismissed for the session
   (`sessionStorage`, read and written in try/catch; a blocked storage still hides it for the page's
   life).
10. **Web pacts.** `servicesApi.pact.test.ts` (new): the four frozen operations states, the
    catalogue, a change and the four error codes (the cooldown with `changeableAt`). The default
    state uses `eachLike` (twelve, nothing pending); the others use `arrayContaining` for the one
    service the screen reads. `fleetApi.pact.test.ts`: the quote, an accepted order, the order in each
    status value (PAID, REJECTED and TIMED_OUT through the status regex on the "being paid" state),
    and `fleet.invalid_quantity`, `fleet.invalid_cabin`, `fleet.model_locked`,
    `fleet.order_not_found` on their frozen states. `homeApi.pact.test.ts`: a negative
    `sevenDayAverage` on the existing unpaid-day state (home-view has no new state this round).

## Consequences

- The Services page depends on the catalogue only for previews; a missing catalogue degrades to
  controls without previews.
- `fleet.model_not_found` on the order endpoints keeps its words but has no order interaction (no
  frozen state answers it there); it stays pinned on `POST /api/fleet/aircraft`.
- PAID, REJECTED and TIMED_OUT are pinned by type and regex, not by a provider state of their own;
  a later round that adds those states can tighten them.
