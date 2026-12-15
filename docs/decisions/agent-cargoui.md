# Decision log: frontend agent, round 13 (cargo, freighters, the cargo track, staff research perks)

Branch `feature/cargo-ui`. Frozen contract: `docs/next/round-13-brief.md` (Rules for all new code, C-c,
C-e, the web states of C-f, U-a to U-e, the web rows of U-g, Part 3). ADR:
`docs/adr/0046-frontend-cargo.md`. Standing rule: never ask the user; every (Recommended) option
taken; each decision logged here.

## Plan

1. **Cargo** (`features/cargo`, new slice): `api/cargoApi.ts` (schemas and the five plain functions),
   `model/queryKeys.ts` (`cargoKeys`, `cargoMutations`), `model/rules.ts` (bands, rate range, the
   demand preview of C-b, service effects, penalty words), `model/messages.ts` (every `cargo.*` code),
   `model/useCargo.ts`, `ui/` (page, summary, routes table, rate form, results table). Dock link,
   `paths.cargo`, route in `App.tsx`.
2. **Fleet**: additive `cargoTonnes`; `model/freighter.ts`; catalogue, buy form and list for a freighter.
3. **Research**: words for the new effects; the `CARGO` track already groups. **Staff**: the perks line.
   **Wallet**: the `cargo` label and the summary read.
4. **Web pacts** on the frozen states: new `cargoApi.pact.test.ts`; new interactions in fleet, staff,
   research and wallet. Regenerated after merging both backend branches.
5. Tests, accessibility, ARCHITECTURE.md section 6 frontend tree, ADR 0046, DONE file last.

## Decisions

1. **Six cargo services, not ten.** The task text says "ten cargo services"; the frozen brief (C-c, C-e:
   "six, in C-c order") defines six and says ten is the source game's number. The brief wins.
2. **`serviceId` and `group` are plain strings**, the characteristic is an enum (as on `/services`):
   an unknown service shows its raw id; a third characteristic would be a contract change.
3. **`GET /services` and `GET /results` are read only once cargo is unlocked.** The locked page has
   nothing to show from them, and no frozen state serves them for a locked player.
4. **`ServiceControl` of `/services` is shared, not copied.** It now takes the label and the preview text
   as props, so the passenger and the cargo services use one radio group, lock and cooldown.
5. **The characteristic values come from `GET /api/cargo` only.** The brief does not say whether the
   `points` of `GET /api/cargo/services` are signed sums or values, so the schema accepts both and no
   screen reads them.
6. **The preview uses today's characteristics and today's capacity**, and says so: the new rate applies
   from the next game day, when the weekday's departures and the services may differ.
7. **After a change**, the answer is written to the cache (as fares and services do) and the cargo
   overview, the cargo services, the operations characteristics and Home are invalidated. Results are
   not: a settled day does not change.
8. **`cargoTonnes` is `.optional()`**; missing or 0 is a passenger aircraft.
9. **`getCashFlowSummary` is new in `walletApi.ts`.** U-g asks for a `web` pact on the wallet summary, and
   pact tests must call real api functions. There is still no cash-flow page (ADR 0025), so only the
   pact calls it today.
10. **Merge of `feature/cargo` and `feature/cargo-upstream` (docs conflicts only).** `ARCHITECTURE.md` and
    `docs/next/feature-inventory.md`: each side's changed rows are kept. Both branches added a **Freighter**
    glossary row; the two are combined into one, with both definitions and both ADR links.
11. **READY files read against the UI: no change needed.** `effectiveFrom` is a date (the pact accepts a date
    or an instant). `changeableAt` can be set while `nextSetting` is null (24 game hours); the forms lock on
    `changeableAt` alone, so this works. All reads work before the unlock; decision 3 stands.
