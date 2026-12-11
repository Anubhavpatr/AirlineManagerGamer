# Decision log: Agent 1 (network-service, branch `feat/network-service`)

The project owner pre-approved every option marked "(Recommended)" for design and scope
questions. Each decision below lists the question, the options, what was chosen and why. The
binding design is [ADR 0008](../adr/0008-network-context.md).

| # | Question | Options | Chosen | Why |
|---|---|---|---|---|
| 1 | Pricing rule? | (a) **base + per-km × great-circle distance, both in `app.network.pricing`, defaults 50,000 + 100/km, whole units; domain function with tests (Recommended)**; (b) fixed price; (c) price tiers by distance band | (a) | Simple, tunable without code, and a long route costs more. |
| 2 | How does the world adapter authenticate? | (a) **Forward the caller's JWT; cache airports for the process lifetime (Recommended)**; (b) a service token | (a) | No service-token mechanism exists; the lookup always happens inside a player's request. Airports change only by migration. |
| 3 | Late `WalletDebited` for a route already cancelled by timeout? | (a) **Log WARN and send a compensating `wallet.CreditRequested`, new `requestId`, reason `route.refund` (Recommended)**; (b) re-activate the route; (c) log only | (a) | The player gets the money back; the route stays cancelled so a second open of the pair (possible after the cancel) is not duplicated. |
| 4 | Payment timeout? | (a) **10 minutes, scheduled job, reason `network.payment_timeout` (Recommended)** | (a) | As the brief. Configurable (`app.network.payment-timeout`). |
| 5 | Refund on close? | (a) **None in 5b (Recommended)** | (a) | Out of scope per brief. |
| 6 | How are the two outbox rows of a request produced? | (a) **Separate domain events `RouteOpeningRequested` and `RoutePaymentRequested`, each one outbox row (Recommended)**; (b) one domain event mapped to two rows | (a) | Every outbox row keeps its own domain event id; the refund needs its own event anyway. |
| 7 | How is a double refund prevented? | (a) **Store `refund_request_id` on the route; a second late debit is a no-op (Recommended)**; (b) derive the refund id deterministically from the debit id | (a) | Explicit and queryable; the wallet then dedups by request id anyway. |
| 8 | Remote call and locks? | (a) **Look up airports before the transaction (non-transactional use case calling a transactional `RouteRequester`) (Recommended)**; (b) inside the transaction | (a) | ADR 0001 rule 3: no remote calls while holding a lock. |
| 9 | World-service down / unexpected answer? | (a) **`503 network.airports_unavailable` (Recommended)**; (b) `500` | (a) | Tells the client to retry; additive code, recorded in ADR 0008. |
| 10 | Timeout job across replicas? | (a) **List overdue ids without lock, cancel each in its own transaction under `PESSIMISTIC_WRITE`, re-check under the lock (Recommended)**; (b) one big transaction | (a) | One aggregate per transaction; replicas serialise per row. |
| 11 | Order of `GET /api/network/routes`? | (a) **Newest first, every status (Recommended)**; (b) only active | (a) | The new-route form shows pending/cancelled outcomes. |
| 12 | `GET`/`DELETE` with a malformed route id? | (a) **`404 network.route_not_found` (Recommended)**; (b) `400` | (a) | Same as an unknown id; reveals nothing. |
| 13 | Wallet answer whose request id matches another player's route? | (a) **Ignore, like an unknown request id (Recommended)**; (b) DLT | (a) | The listener must ignore answers it does not own; cannot happen with UUID request ids. |
| 14 | Envelope fields of the wallet commands? | (a) **`aggregateType` `Wallet`, `aggregateId` = `playerId` (Recommended)** | (a) | Matches ADR 0006 and wallet-service's own tests. |
| 15 | HTTP client types outside `adapter.in.web` (ArchitectureTest)? | (a) **Allow `adapter.out.world` explicitly (Recommended)**; (b) hand-written `java.net.http` client | (a) | The ACL adapter is exactly where an HTTP client belongs (section 4: "http clients (with ACL mapping)"). |
| 16 | Root `build.gradle.kts` (not in the owned-file list)? | (a) **Add network-service to `serviceModules` (Recommended)** | (a) | Without it the module gets no Boot plugin and the build fails. Flagged for the merge. |
| 17 | Integration test clock for the timeout? | (a) **A mutable test `Clock` (`@Primary`) and calling the job directly, scheduled run disabled (Recommended)**; (b) a short real timeout | (a) | Deterministic; a short real timeout races with consumer start-up. |
| 18 | Who declares `wallet.wallet.commands.v1` in dev? | (a) **network-service declares it too (`NewTopic`, same settings) (Recommended)**; (b) only wallet-service | (a) | The outbox relay stops its batch on a failed send, so without the topic network's own route events would wait until wallet-service has started once. Declaring an existing topic is a no-op. |
| 19 | ARCHITECTURE.md consumer table (section 7) | (a) **Add the `network-service` consumer row (Recommended)** | (a) | Section 7 rows are in scope; the row documents the DLT name. Section 9's schema list was not touched (outside the allowed edits): Agent 4 may add `network-service: network` there. |
