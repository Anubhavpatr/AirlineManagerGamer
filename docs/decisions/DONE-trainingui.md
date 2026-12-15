# DONE: frontend agent, round 12 (`feature/training-ui`)

Brief: `docs/next/round-12-brief.md` (Part 3, the web rows of T-h and M-e). ADR:
`docs/adr/0043-frontend-training-market-loans-forecast.md`. Decisions: `docs/decisions/agent-trainingui.md`
(1 to 17). `feature/training` and `feature/market-loans` are merged into this branch (`--no-ff`, no
conflicts); the web pacts were regenerated after both merges.

## What changed

- **`/staff`**
  - Levels (recruits, entry level, professionals, managers) next to the round 10 counts; the wages per
    level.
  - A **Training** section: the four areas in T-b order, each with its three characteristics, the
    entry and professional counts and three gauge meters (units of 40, full gauges, points); points
    from training per characteristic.
  - The train form: area, step `ENTRY | PROFESSIONAL | MANAGER`, workers 1..eligible (at most 1,000),
    the cost preview from `wages.trainingCost`, and a confirm dialog. It is polled with
    `usePollUntilSettled` on `GET /api/staff/training/{id}` until `TRAINED`, `REJECTED` or `TIMED_OUT`,
    with one message per status (TRAINED shows `trained` and the refunded rest). A `training.pending`
    found on load is followed too. "Still processing" offers "Check again".
  - The six `staff.*` training codes are mapped to words.
  - A **Managers** panel: managers, coverage (`covered` of `permanent − managers`), the saving per
    day, and the over-ratio surcharge as an alert.
- **Characteristics panel**: "+N from training" per characteristic when the `training` block is
  present.
- **`/bank`** gains a **Market loans** section:
  - The rating card: rating and word, a score meter from `ratingFloor` to `nextRatingAt`, capacity,
    outstanding and what is left, the pending forecast, and the judgements with their words, score
    change and rating after.
  - The market-loan form: bank, amount, term and the forecast **prefilled with the `today + 8`
    estimate**, plus the live market quote with the rating's adjustment.
  - The structural forecast table: four days, five columns, `ACTUAL` marked.
  - Every `banking.*` market code is mapped to words, `capacity` / `outstanding` included.
  - The loans list shows each loan's kind and its forecast (waiting or judged).
- **Keys and invalidation**:
  - `staffKeys.training.poll`, `staffMutations.train`; `bankingKeys.rating()`,
    `bankingKeys.marketQuote(...)`, `bankingMutations.takeMarket`; `forecastKeys` (operations).
  - A settled training invalidates staff, the wallet and Home, and when `TRAINED` the characteristics
    too.
  - A market loan invalidates the loans, the rating, the wallet and Home.
- **Fleet orders (P12)**: `PAID`, `REJECTED`, `TIMED_OUT` read on "has a paid order", "has a rejected
  order", "has a timed-out order"; the status regex is dropped (exact values).
- **Web pacts** (`contracts/pacts/web-*.json`, regenerated and committed):
  - staff: 25 interactions;
  - banking: 40;
  - operations: 35;
  - fleet: 45.
  
  Every new interaction calls the real api function on a frozen provider state. `npm run test:pact`
  run twice: the second run changes nothing.
- **Docs**: ADR 0043, ARCHITECTURE.md section 6 frontend tree, the decision log.

## Checks run (Windows, Node 22)

- `npm ci`; `npm test`: 95 files, 952 tests, all green.
- `npm run build`: green (tsc + vite; only the existing chunk-size warning).
- `npm run test:pact`: 13 files, 229 tests, green twice; the second run leaves `contracts/pacts`
  unchanged.
- **Extra check, not required:** `./gradlew :services:{staff,banking,operations,fleet}-service:test --tests
  "*WebHttpPactProviderTest" --offline` against the regenerated files. All web interactions verify:
  staff 25, banking 40, operations 35, fleet 45, 0 failures. A script also confirmed that every
  provider state in the four web pact files has a `@State` in its provider.

## What depends on backend fields

- `GET /api/staff`: `levels`, `training` (`areas[].gauges[].units` as the whole fill, `points`,
  `pending`), `managers` (`surchargePerDay` the whole surcharge) and `wages.trainingCost`.
  - All of them are optional: without them `/staff` shows no Training or Managers section and no cost
    preview.
- `POST /api/staff/training`, `GET /api/staff/training/{id}`: `trained` (nullable).
- `GET /api/operations/characteristics`: `training` (optional).
- `GET /api/operations/forecast`: required by the forecast table and the prefill. If it fails, the
  section shows an error and the forecast field stays empty, but the rest of `/bank` works.
- `GET /api/banking/rating` and `/market-quote`, and `POST /market-loans`: these are new endpoints and
  are parsed strictly. `forecastGameDay` is read as text, whether an ISO date or a number.
- `GET /api/banking/loans`: `kind` and `forecast` (optional; without `kind` a loan is shown as express).

## Not done, and why

- **`nextRatingAt: null` (AAA) has no web pact interaction.** No frozen provider state serves AAA. The
  schema, the score bar rule and a page test cover it.
- **The judged-without-a-result loan (`forecast.actual` null with a `scoreChange`) is pacted on the
  rating only**, not on `GET /loans`. Its rendering is unit-tested.
- **The fleet "order status interactions" of the brief's test list are the pact interactions above.**
  The fleet UI already handled every order status in round 11 and is unchanged.

## Not verified locally

- No browser run of the pages (no Docker, by the standing rules). The look and keyboard use were
  checked through the DOM in tests only, not visually.
- The e2e smoke (integrator) and `./gradlew build` / `./gradlew pactConsumerTests` over the whole repo
  were not run. Only the four providers' web verifications above were run.
- One existing round 6 fleet test had a 2 s wait that timed out under the larger parallel suite. It
  passes alone, and its wait was widened (decision 17); the behaviour it tests is unchanged.
