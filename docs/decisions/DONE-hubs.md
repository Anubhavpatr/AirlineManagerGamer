# DONE: hubs, paid audits and subsidised route prices (Agent 2)

Branch `feat/network-hubs-audits` (worktree `AM-hubs`). Not pushed, not merged.
Design: [ADR 0015](../adr/0015-network-hubs-audits-and-pricing.md). Decisions:
[agent-hubs.md](agent-hubs.md) (28 entries, all taken as "Recommended").

## Status

- `./gradlew :services:network-service:build` **passes**: 179 unit, web-slice and ArchUnit tests,
  0 failures (`ArchitectureTest` 9/9).
- The Testcontainers tests (`NetworkServiceIntegrationTest`, `HubsAndAuditsIntegrationTest`) were
  **compiled but not run** locally, as the brief says (no Docker). CI runs them with `integrationTest`.
- Only `services/network-service`, `ARCHITECTURE.md` (Network rows, section 7 rows and topics,
  glossary), ADR 0015 and the two decision files changed. No other service, gateway, compose, CI,
  frontend or `settings.gradle.kts`. V1 is untouched; new migrations are V2–V4.

## Commits

| Commit | What |
|---|---|
| `9ba0c2f` docs(network): ADR 0015 | ADR and decision log |
| `eacac50` feat(network): domain model | `Hub`, `RouteAudit`, `Route` + hubId/gross/discount, `HubPricing`, `DiscountCurve`, `RoutePricing`, `AuditPricing`, `DemandEstimator`, `AuditResult`, events, 5 exceptions; domain tests |
| `7165f87` feat(network): use cases | buy hub, hub queries, route request under hub row lock, route quote, audits, wallet answers and timeout for 3 kinds; application tests |
| `27453e6` feat(network): persistence | V2 `hub`, V3 route columns (nullable, `hub_id` not backfilled), V4 `route_audit`; JPA entities and adapters |
| `64744bd` feat(network): world ACL | reads `countryName`, `continent`, `annualPassengers`, `trafficStars`, `taxPerFlight` |
| `3d00822` feat(network): web and messaging | hub, audit and quote endpoints; `network.hub.events.v1`; additive route payload fields; config `app.network.*` |
| `7856d82` test(network): Testcontainers | shared singleton containers; hub, audit and concurrency sagas |
| `ef69233` docs(network): ARCHITECTURE | context row, topics, event catalogue, consumer row, glossary |
| (this file) docs(network): DONE report | |

## Files changed

- **Domain**: `domain/model/` new `AirportMarket`, `AirportProfile`, `AuditId`, `AuditPricing`,
  `AuditResult`, `AuditStatus`, `DemandEstimator`, `DiscountCurve`, `Hub`, `HubId`, `HubPricing`,
  `HubStatus`, `RouteAudit`, `RoutePricing`, `RouteQuote`, `WeeklyDemand`; changed `Route`,
  `RouteStatus`, `PaymentOutcome`. `domain/event/` new `HubOpened`, `HubPurchaseCancelled`,
  `HubPaymentRequested`, `HubRefundRequested`, `AuditPaymentRequested`, `AuditRefundRequested`;
  changed `RouteOpeningRequested`, `RouteOpened`. `domain/exception/` new `HubRequiredException`,
  `TooCloseException`, `HubAlreadyExistsException`, `HubNotFoundException`, `AuditNotFoundException`.
- **Application**: ports in (`BuyHub*`, `GetHubsQuery`, `HubView`, `HubQuoteView`, `QuoteRouteQuery`,
  `RouteQuoteView`, `RequestAudit*`, `GetAuditsQuery`, `AuditView`, `OverduePayment`; `RouteView`
  extended), ports out (`HubRepository`, `RouteAuditRepository`, `HubRouteStats`; `AirportCatalogue`
  now returns `AirportProfile`; `RouteRepository` + `countOpenedAtHub`, `activeRouteStatsByHub`),
  services (`BuyHubService`, `HubPurchaser`, `GetHubsService`, `QuoteRouteService`,
  `RequestAuditService`, `AuditRequester`, `GetAuditsService`; changed `OpenRouteService`,
  `RouteRequester`, `HandleWalletAnswerService`, `PaymentTimeoutService`).
- **Adapters**: web `HubController`, `AuditController` + DTOs, `RouteController` (`GET /quote`),
  `ApiExceptionHandler`; messaging payloads `HubOpenedPayloadV1`, `HubPurchaseCancelledPayloadV1`,
  route payloads, `NetworkTopics`, `OutboxDomainEventPublisher`; persistence `Hub*`, `RouteAudit*`,
  `AirportMarketColumns`, route entity/adapter; world `WorldAirportV1`, `WorldAirportCatalogue`;
  `PaymentTimeoutJob`, `WalletEventsListener` (comments/logging only).
- **Config**: `NetworkProperties`, `UseCaseConfig`, `KafkaTopicConfig`, `application.yml`.
- **Migrations**: `V2__create_hub.sql`, `V3__add_route_hub_and_pricing.sql`, `V4__create_route_audit.sql`.
- **Tests**: new `PricingRulesTest`, `HubTest`, `RouteAuditTest`, `HubAndAuditUseCasesTest`,
  `HubControllerTest`, `AuditControllerTest`, `NetworkIntegrationTestSupport`,
  `HubsAndAuditsIntegrationTest`; updated `Fixtures`, `RouteTest`, `InMemoryFakes`,
  `RouteUseCasesTest`, `RouteControllerTest`, `OutboxDomainEventPublisherTest`,
  `WorldAirportCatalogueTest`, `NetworkServiceIntegrationTest`.

## HTTP API (all under `/api/network`, JWT required)

| Method and path | Result |
|---|---|
| `GET /hubs` | the player's hubs, oldest first, every status, with route count and total km |
| `GET /hubs/quote?iata=` | `{iata, price, free, hubsOwned}` |
| `GET /hubs/{hubId}` | one hub (**added**, not in the brief; 404 `network.hub_not_found`) |
| `POST /hubs {iata}` | 202 `{hubId, status, price}`; first hub `ACTIVE` and free, later ones `PENDING_PAYMENT` |
| `GET /routes/quote?from=&to=` | `{from, to, distanceKm, grossPrice, discountPercent, price, routesOpenedAtHub, nextDiscountPercent}` |
| `POST /routes`, `GET /routes`, `GET /routes/{id}` | as before, plus `hubId`, `grossCost`, `discountPercent` |
| `POST /audits {from, to}` | 202 `{auditId, status, cost}` |
| `GET /audits?from=&to=` | newest first, both filters optional |
| `GET /audits/{auditId}` | with `result` (distance, route category, stars, tax, demand per class, gross price, discount, price) once `COMPLETED` |

Error codes: `network.hub_required` 409, `network.too_close` 400, `network.hub_exists` 409,
`network.hub_not_found` 404, `network.audit_not_found` 404, a missing query parameter
`request.invalid` 400. Wallet reasons: `hub.purchase`, `hub.refund`, `route.audit`, `audit.refund`.

## Questions about the contract (decided, needing a nod from the owner)

1. **Discount counter is derived, not stored.** The domain notes describe a "routes ever opened at
   this hub" counter. I count the hub's routes whose status is not `CANCELLED`, while holding the
   hub row under `PESSIMISTIC_WRITE`. The behaviour is the same: closing does not give the step back,
   a payment cancellation does, and a new hub starts at 70 %. This way only one aggregate is
   written per transaction and there is no second row lock to deadlock on (ADR 0015, difference 1).
2. **`GET /hubs/{id}` was added.** The frontend needs it to poll a pending purchase. This is an
   addition, not a change.
3. **When audit data is captured.** Airport market data is captured **when the audit is
   requested**. The route quote (discount step) is captured **when the payment is confirmed**. The
   wallet listener has no caller JWT to call World with (ADR 0015, difference 3).
4. **Audits follow the route rules.** An audit returns `network.same_airport` and `network.too_close`
   like a route request would; the brief only named `hub_required`.
5. **What `hubsOwned` counts.** In the hub price, `hubsOwned` counts `PENDING_PAYMENT` and `ACTIVE`
   hubs. That way two quick purchases cannot both get the cheaper price.
6. **Where the brief was found.** `hubs-route-buying-brief.md` and `feature-inventory.md` sit at the
   repository root, not in `docs/next/`. I left them where they are.

## What Agent 4 must watch when merging

- **World fields must exist.** Network now *requires* `runwayCategory`, `annualPassengers`,
  `trafficStars` and `taxPerFlight` on world-service's `AirportResponse`. If any of them is missing
  or out of range, buying a hub, opening a route, quoting and auditing all answer
  **503 `network.airports_unavailable`**. World's round 4 change has to be merged first, or at the
  same time. `countryName` and `continent` are optional.
- **Existing players need a hub before they can open routes.** Old routes keep working (`hub_id`
  stays null, `gross_cost` is the old cost, the discount is 0). The frontend must offer "buy hub"
  (the first one is free) before "open route", or players get 409 `network.hub_required`.
- **Route events gained fields.** `RouteOpeningRequested` gained `hubId`, `grossCost` and
  `discountPercent`; `RouteOpened` gained `hubId`, which is null for old routes. Both stay v1. I
  checked fleet-service `RouteEventsListener` and home-view's `RouteOpenedV1` (read only): both use
  `@JsonIgnoreProperties(ignoreUnknown = true)`, so they need no change.
- **New topic `network.hub.events.v1`** (key `playerId`). It is declared in network-service's
  `KafkaTopicConfig` for dev; prod IaC has to add it. Nothing consumes it yet.
- **Wallet answers.** Fleet and home-view also read `wallet.wallet.events.v1` and will see answers
  for the new reasons. They already ignore unknown request ids. Wallet-service's `Reason` checks only the format
  (a lowercase dotted code), which all four new reasons meet; if an allow-list is added later, it
  needs them.
- **Migrations V2–V4.** If another branch also adds network migrations, renumber theirs or mine at
  merge time. Never edit V1.
- **Gateway.** It already proxies `/api/network/**`, so it needs no change.
- **ARCHITECTURE.md.** I edited only the Network row and the Network↔Wallet bullet in section 3,
  section 7 (topic bullets, event catalogue rows, the network-service consumer row) and the
  glossary (Hub extended; Gross price, Discount, Audit, Traffic stars added). These may conflict
  textually with other agents' edits to the same tables.
- **Integration tests.** They now share singleton containers through
  `NetworkIntegrationTestSupport`. CI is the first place they run; if one fails there, look first at
  the world stub fields and the hub-first set-up.
- **Listener tests.** `WalletEventsListenerTest` is unchanged, because the listener still only
  forwards `requestId` answers. Routing those answers to a route, hub or audit is tested in
  `HubAndAuditUseCasesTest` and the integration tests.
