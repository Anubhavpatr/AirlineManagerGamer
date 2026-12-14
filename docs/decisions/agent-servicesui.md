# Decision log: frontend agent, round 11 (Services page, multiple-aircraft orders, crisis card)

Branch `feature/services-ui`. Frozen contract: `docs/next/round-11-brief.md` (Rules for all new code,
Part 1 S-a and S-d, S-e web row, Part 2 F-c and F-d web row, Part 3). ADR:
`docs/adr/0040-frontend-services-orders-crisis.md`. Standing rule: never ask the user; every
(Recommended) option taken; each decision logged here.

## Plan

1. `features/services` slice in the shape of `staff`:
   - `api/servicesApi.ts`: zod schemas `ServicesSchema` (`GET /api/operations/services` and the 200
     of the PUT), `ServiceCatalogueSchema` (`GET /api/operations/services/catalogue`),
     `SERVICES_ERRORS` (the four `operations.*` codes of S-d); plain exported functions
     `getServices`, `getServiceCatalogue`, `changeService` (the pact test calls them).
   - `model/queryKeys.ts`: `servicesKeys` (one object: `all`, `overview()`, `catalogue()`) and
     `servicesMutations` (`change`).
   - `model/rules.ts`: plain rules: labels, the five settings, `isSettingLocked`, `settingEffect`
     (the preview from the catalogue entry), `effectText`, `isPending`, `isChangeable`,
     `cooldownText`, `servicesByGroup`, `signedPoints`, `costPerPassengerText`.
   - `model/messages.ts`: the four codes in words; `cooldownFrom(error)` for the 409's `changeableAt`.
   - `model/useServices.ts`: overview query, catalogue query (static: `staleTime: Infinity`),
     change mutation (200 written to the cache; invalidates services, operations characteristics and
     Home; a 409 re-reads the services).
   - `ui/ServicesPage.tsx` (owns the hooks), `ui/ServiceControl.tsx` (one service: a radio group of
     five settings in a fieldset, each with its effect preview, Apply button), `ui/ServicesTotals.tsx`.
   - Dock link "Services", `paths.services = "/services"`, route in `App.tsx`.
2. Characteristics panel: the additive `services` part per characteristic, `.optional()`.
3. Fleet: `getOrderQuote`, `placeOrder`, `getOrder` + schemas and the two new error codes in
   `fleetApi.ts`; `orderKeys` (one object, under the `fleet` root); `model/orders.ts` plain rules
   (quantity bounds and draft error, `discountPercentText`, `isOrderSettled`, progress and status
   words); `model/useOrderQuote.ts`; `model/useAircraftOrder.ts` (POST, then `usePollUntilSettled` on
   `GET /api/fleet/orders/{id}` until COMPLETED / REJECTED / TIMED_OUT; PAID keeps polling;
   invalidates the fleet and Home); `BuyForm` gains the quantity control and the quote; quantity 1
   keeps `POST /api/fleet/aircraft`.
4. Home: `model/crisis.ts` (`shouldShowCrisisCard(home)`, session dismissal with try/catch around
   `sessionStorage`), `ui/CrisisCard.tsx`, placed under the standing widget.
5. Web pacts: `servicesApi.pact.test.ts` (new), new interactions in `fleetApi.pact.test.ts` and
   `homeApi.pact.test.ts`; regenerate `contracts/pacts/web-*.json` after merging the backend branches.
6. Tests per the brief; ARCHITECTURE.md section 6 frontend tree; ADR 0040; DONE file last.

## Decisions

1. **Services feature owns its api module although the endpoints are operations'.** The page is its
   own slice (`features/services`), like the brief's `servicesKeys`; the requests go to
   `/api/operations/services…` and the pact file stays `web-operations-service.json` (the provider is
   operations). The characteristics schema stays in `features/operations`.
2. **`serviceId` and `group` parsed as strings, not enums.** The page orders and labels them from
   its own constants and falls back to the raw id, so a thirteenth service in a later round does not
   break the whole read (the zod rule: an unknown value must not fail the screen). The characteristic
   names in the catalogue are parsed with the existing `CHARACTERISTICS` enum (frozen, six values).
3. **`points` values and `costPerPassenger` are signed integers.** Services take points away from
   the counterweight and budget settings save money (S-a), so neither is `.min(0)`.
4. **The characteristics' `services` part: an object keyed by characteristic, optional.** S-d says
   "gains per characteristic an additive `services` (points from services, integer)". The existing
   per-characteristic parts are top-level objects keyed by characteristic (`values`,
   `researchPoints`), so the frontend reads `services: { VALUE_FOR_MONEY: n, … }` with every key
   optional and the block `.nullable().optional()`. Checked against `feature/services` before the
   merge (see the reconciliation entry below if it differed).
5. **The five-step control is a radio group with an Apply button.** One `fieldset` per service with
   its label as `legend`; the five settings are native radio inputs (keyboard: arrows move, Space
   selects), each labelled "−2 Budget+" … "+2 Premium+" and described by its effect preview. Apply
   sends the PUT, so a stray arrow key never changes the airline. Locked settings (±2 without the
   unlock) are disabled radios with "Locked" and a link to Research; during the cooldown the whole
   fieldset is disabled and the game time of `changeableAt` is shown.
6. **The draft starts at the pending setting when there is one**, else today's; Apply is enabled only
   when the draft differs from it.
7. **Preview = the setting's own effect, from the catalogue**: `points[M] = s × mainPerStep`,
   `points[W] = −s × counterPerStep`, cost `s × costPerStep` cash per passenger (S-a). It is the
   effect of that setting against neutral, not a difference against today's setting, so the text
   reads the same whatever is set now. Plain function `settingEffect`, tested for all twelve services
   at −2, 0, +2.
8. **`orderKeys` is its own object under the fleet root** (`["fleet", "orders", …]`), so
   `fleetKeys.all` still clears everything of the feature and the order poll does not share keys with
   the aircraft polls.
9. **Quote only for quantity > 1.** Quantity 1 keeps the old endpoint and has no discount, so no quote
   is read; the hint says "Order 2 or more to get a discount". The quote is read through React Query
   (`orderKeys.quote(modelId, quantity)`) after the quantity input settles (debounced 300 ms); the
   button shows the quote's total.
10. **`discountBp` as a percentage with one decimal**: `(bp / 100).toFixed(1)` → "4.5 %", "0.0 %"
    (the brief: one decimal). The cap the same way.
11. **Order progress lives on the Fleet page, not in the dialog.** The dialog closes on 202 (like a
    single purchase); a status line "Order of 3 KS-40: 1 of 3 aircraft created" follows the poll; the
    final status reads "complete", "rejected: not enough cash" or "not confirmed in time". A slow poll
    shows "Still processing" with Check again (the staff pattern).
12. **Crisis card condition**: `standing.sevenDayAverage` is a number and `< 0`; null, missing or a
    missing `standing` hide it. Dismissal key `am.crisisCard.dismissed` in `sessionStorage`; reads and
    writes in try/catch (a blocked storage keeps the card dismissible for the page's life through
    React state).
13. **Crisis card tips (our words), five**: audit routes and keep the profitable ones (Operations),
    borrow to bridge the gap (Bank), hire agency workers permanently (Staff), research to unlock
    cheaper and better options (Research), move services to their budget side for a while (Services).
    Each tip links to its page.
14. **Services pact: `eachLike` for the default state, `arrayContaining` for the others.** The default
    state lists twelve services with nothing pending, so one template with `nextSetting`,
    `effectiveFrom` and `changeableAt` null (minimum twelve) pins it. In the other three states the
    provider sets one service (pending, unlocked, changed today) and leaves the rest neutral, and the
    brief does not freeze which one is pending in "has services with a pending change": those
    interactions use `arrayContaining` (Pact V4 "array contains") with the one service the screen
    reads, by type for the pending state and `LOUNGES` exactly for the other two. The PUT success
    uses "has default services" and `PUT LOUNGES {setting: 1}` (the e2e step of the brief). The
    cooldown's ProblemDetail pins `changeableAt` (the page shows it). `gameDay` null has no frozen
    provider state: covered by the schema test only.
15. **Order status per value.** F-d freezes two order states ("being paid", "completed"). PAID,
    REJECTED and TIMED_OUT are pinned through the status regex on the "being paid" state (the staff
    hiring pattern of round 10): the provider answers PAYMENT_PENDING, which the regex accepts, and the
    consumer test proves the page parses each value. `fleet.model_not_found` is not pinned for orders:
    no frozen state answers it on the order endpoints (fleet's "cannot order some aircraft" prices an
    unknown model as KS-40, checked on `feature/fleet-orders`); the code keeps its words and its
    existing interaction on `POST /api/fleet/aircraft`.
16. **Negative `sevenDayAverage` on Home.** Not pinned before. home-view has no state with a loss on
    average and no backend change is allowed this round, so the interaction uses the existing
    "has a full dashboard" state with `integer(-4100)`: the provider's 20,000 matches the type, and
    the consumer test runs `shouldShowCrisisCard` on the parsed answer. (A first version used the
    unpaid-day state with the full operations block; the local home-view verification failed on its
    null `revenue` / `costs`, so it moved to the full dashboard state.)
17. **Order and quote examples.** Order id `0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e66` (the id fleet's
    provider answers for an accepted order), KS-40 with 30/6/0 seats, 3 aircraft: 300 bp, 1,164,000
    each, 3,492,000 in all, cap 600 (F-a with the base cap). An unknown order id `…9e99` answers
    `fleet.order_not_found` in "sees the catalogue".
18. **The order poll lives in the order's status line, mounted only while an order is followed.**
    A first version called `usePollUntilSettled` for orders in a page-level hook with no ids while idle;
    with that third poll instance on the Fleet page, the existing test "gives up polling a pending order
    after the timeout with 'still processing'" failed in two of three runs (the aircraft payment poll
    stopped without the "Still processing" render inside the test's 2 s), and passed every run without
    it. The split: `usePlaceOrder` (the POST and the followed order, page level) and `useFollowOrder`
    (the poll, inside `ui/OrderStatus.tsx`, keyed by the order id). Both versions of the test then
    passed five runs out of five. The rule is unchanged: polling only through `usePollUntilSettled`.
