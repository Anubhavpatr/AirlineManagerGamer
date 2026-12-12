# Decision log: Agent 2 (network hubs, audits and pricing, branch `feat/network-hubs-audits`)

The project owner pre-approved every option marked "(Recommended)". Each decision lists the
question, the options, what was chosen and why. The binding design is
[ADR 0015](../adr/0015-network-hubs-audits-and-pricing.md).

| # | Question | Options | Chosen | Why |
|---|---|---|---|---|
| 1 | The brief and the feature inventory are at the repository root, not in `docs/next/` as the task says. Copy them? | (a) **Read them where they are; do not move or copy (Recommended)**; (b) copy to `docs/next/` | (a) | The brief says "copy this file to docs/next"; that is shared material another agent or the integrator may also copy. Touching it risks merge conflicts and it is not in my file list. Flagged for Agent 4. |
| 2 | How is "routes opened at the hub" (`n`) kept? | (a) **Derived: count of the hub's routes in PENDING_PAYMENT, ACTIVE or CLOSED, under the hub row lock (Recommended)**; (b) a counter column on `hub` changed in the route transactions | (a) | (b) changes two aggregates per transaction and needs hub locks from the wallet listener and the timeout job in the opposite order (deadlock risk). (a) gives the same numbers with one aggregate per transaction. Recorded as difference 1 in ADR 0015. |
| 3 | Where does the audit result come from at payment confirmation? | (a) **Snapshots fetched through the World ACL at request time, stored on the audit; result computed from them at confirmation (Recommended)**; (b) call World from the listener | (a) | The listener has no caller token and world-service requires one (ADR 0008). Matches the domain notes ("computed from the airport snapshots"). |
| 4 | Which hubs count as "owned" for the price and the free first hub? | (a) **PENDING_PAYMENT and ACTIVE (Recommended)**; (b) ACTIVE only | (a) | With (b) two purchases at once both get the lower price, or two free hubs. |
| 5 | Serialising hub purchases | (a) **Advisory lock `network.hub.player:<playerId>`, plus partial unique indexes as backstop (Recommended)**; (b) only indexes | (a) | ADR 0001: lock unique values before checking; per player because the price depends on the player's other hubs. |
| 6 | `network.hub_not_found` has no endpoint in the contract | (a) **Add `GET /api/network/hubs/{id}` (own only) (Recommended)**; (b) leave the code unused | (a) | Additive, mirrors routes and audits, lets the UI poll a pending purchase. |
| 7 | Audit validation | (a) **Same airport rules as a route: different airports, at least 100 km (Recommended)**; (b) no checks | (a) | An audit of a route that cannot be opened is wasted money. |
| 8 | Route quote errors | (a) **Same as the purchase: hub_required 409, too_close 400, same_airport 400 (Recommended)** | (a) | The quote is the purchase without the side effects. |
| 9 | Hub quote for an airport the player already owns | (a) **Answer the quote; only the purchase says `hub_exists` (Recommended)**; (b) 409 | (a) | The airport browser may quote many airports; an error there helps nobody. |
| 10 | Net price rounding | (a) **`gross − floor(gross × pct / 100)` (Recommended)** | (a) | Whole units; exact with the defaults (gross is a multiple of 100). |
| 11 | Discount rounding | (a) **BigDecimal, round half up (n = 1 → 59.5 → 60 %) (Recommended)**; (b) `Math.round` on doubles | (a) | `70 × 0.85` is not exactly 59.5 in binary floating point; BigDecimal makes the boundary deterministic. |
| 12 | Hub price arithmetic | (a) **BigDecimal, round half up to whole CASH (Recommended)** | (a) | 0.01 and 0.5 are decimal factors; never `double` for money. |
| 13 | Demand scale factor (the brief says "proportional to") | (a) **0.001 (DXB–LHR ≈ 12,840 a week each way) (Recommended)**; (b) 0.0015 | (a) | Plausible numbers next to the 6a aircraft; it is a placeholder for phase 7, in config. |
| 14 | Demand split rounding | (a) **business = floor(15 %), first = floor(5 %), economy = the rest (Recommended)** | (a) | The parts always sum to the total. |
| 15 | Audit tax per flight and traffic stars: which airport? | (a) **The destination's (Recommended)**; (b) both | (a) | The brief: audit fee uses `trafficStars(destination)`; the audit reveals the destination. |
| 16 | Traffic stars and tax computed in network too? | (a) **No, take World's numbers (Recommended)**; (b) duplicate the thresholds | (a) | One source of truth; the frozen contract delivers both. |
| 17 | ACL strictness for the new fields | (a) **Numbers required and range-checked (else 503 `network.airports_unavailable`); `countryName`, `continent` optional (Recommended)** | (a) | Hub price, fee and demand need the numbers; the two strings are not used by any rule. |
| 18 | Old routes' new columns | (a) **`hub_id` null (no backfill); `gross_cost`/`discount_percent` backfilled to cost and 0; columns nullable (Recommended)** | (a) | Brief: no hub backfill. Gross = cost and 0 % is what they paid. Nullable keeps the previous app version working during a rolling deploy. |
| 19 | Validating config numbers | (a) **Domain value objects reject bad values; app fails at startup; discount start ≤ 99 (Recommended)** | (a) | A 100 % discount gives a zero debit, which the wallet refuses (DLT). |
| 20 | Order of `GET /api/network/hubs` | (a) **Oldest first (first hub first), every status (Recommended)**; (b) newest first | (a) | The first hub is the airline's home; a pending or cancelled purchase is still shown. |
| 21 | `GET /api/network/audits` filters | (a) **`from` and `to` both optional; newest first (Recommended)** | (a) | Works for "all my audits" and for one route. |
| 22 | Missing query parameter | (a) **`400 request.invalid` (Recommended)** | (a) | Same code as a malformed body. |
| 23 | Payment timeout across three aggregates | (a) **One job; the query lists overdue routes, hubs and audits; each cancelled in its own transaction under its row lock (Recommended)** | (a) | Same pattern as ADR 0008. |
| 24 | Integration tests share containers | (a) **Singleton Postgres and Kafka in a shared base class, so both test classes reuse one Spring context (Recommended)**; (b) separate containers per class | (a) | Halves CI time; per-class `@Container` would restart containers under a cached context. |
| 25 | Existing integration tests open routes without a hub | (a) **Give each player a free hub first (Recommended)** | (a) | The new rule applies to them too. |
| 26 | The pair race test sent `LHR→DXB` too, which now needs a second (paid) hub | (a) **Send every request from the player's free DXB hub in different spellings (Recommended)**; (b) insert an LHR hub row by SQL | (a) | Still tests one route per pair under concurrency without bypassing the service. |
| 27 | Glossary already had **Hub** ("an airport where an airline is based") | (a) **Keep the sentence and add the Network meaning (Recommended)**; (b) replace it | (a) | Other contexts (Player's airline) use the same word; additive. |
| 28 | ADR example figures | (a) **Correct DXB–LHR to 5,497 km / 599,700 gross / 179,910 net / ≈ 12,840 pax a week, as computed by the code (Recommended)** | (a) | The first draft reused a hand-typed 5,479 km; the unit test caught it. |
