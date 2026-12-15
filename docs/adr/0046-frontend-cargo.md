# ADR 0046: Frontend cargo, freighters, the cargo research track and staff perks

- Status: accepted
- Date: 2026-12-15
- Builds on: ADR 0013 / 0022 (frontend fleet), ADR 0029 (research, wallet), ADR 0034 (frontend pacts,
  consumer `web`), ADR 0037 / 0043 (the staff slice), ADR 0040 (services and orders). The round 13 brief
  (`docs/next/round-13-brief.md`: "Rules for all new code", C-b, C-c, C-e, the web states of C-f, U-a to
  U-e, the web rows of U-g, Part 3). The backend was written in parallel by two other agents.
- Decision log: `docs/decisions/agent-cargoui.md`.

## Purpose

Round 13 adds cargo: every route has a cargo market with a rate the player sets, freighters carry the
goods, and six cargo services move two cargo characteristics. The web app gets a `/cargo` page and shows
freighters, the cargo research track and the staff research perks on the existing pages. It was built
against the frozen tables of the brief; calls are mocked in the unit tests and pinned in the `web` pacts.

## Decisions

1. **A new slice, `features/cargo`.** Cargo is its own bounded context with its own API, so it does not
   grow `operations`. One page, `/cargo`, reached from the action dock. Keys are in `cargoKeys`.
2. **The lock is the server's `unlocked`.** A locked player sees one card with a link to Research, and the
   page reads only `GET /api/cargo`; services and results are read once unlocked.
3. **The demand preview is a client copy of the brief's formulas** (`cargoPreview` in `model/rules.ts`),
   with the same rounding and order: rate factor, demand, `COVERAGE`, capacity, `TRANSIT`. It uses today's
   characteristics and capacity and says it is an estimate, because the rate applies from the next game day.
   The server stays the authority: the preview is never sent.
4. **`ServiceControl` is shared** by the passenger and the cargo services. It takes the label and the effect
   text as props instead of a catalogue entry, so locks, pending text and the cooldown in game time behave
   the same on both pages.
5. **Rates and services change once per game day.** The form locks until `rateChangeableAt` or
   `changeableAt` in game time, with one re-render at that instant and no polling. If the client's copy was
   stale, the 409's `changeableAt` locks it.
6. **Invalidation.** The answer of a change is written to the cache. The cargo overview, the cargo services,
   the operations characteristics (passenger-demand penalty) and Home are invalidated; results are not.
7. **A freighter is `cargoTonnes > 0`**, an additive optional field. Its buy form has no cabin inputs and
   sends zeros, its list row shows tonnes and no cabin action. Quote, order, assignment, schedule, checks
   and sale are unchanged.
8. **Research and staff perks are words only.** The `CARGO` track already groups by the server's `track`.
   Wages and manager cover arrive already discounted (U-e), so the client never applies a perk itself; the
   optional `perks` block is one line on `/staff`.
9. **Accessibility.** Characteristics are `role="meter"` with a text alternative; the penalty is a
   `role="alert"`; the rate input is labelled and tied to its hint and error; statuses are words, not
   colour alone; tables have captions and row headers.
10. **Pacts.** `cargoApi.pact.test.ts` has one interaction per variant the page distinguishes and one per
    error code, on the frozen states. Fleet, research, staff and wallet gain the states of U-g.

## Consequences

- The preview repeats server rules: a change to C-b must change `rules.ts` too. The pacts do not catch a
  changed formula, only a changed shape.
- `GET /api/wallets/me/summary` now has a client function, used only by its pact. There is still no
  cash-flow page.
- Cargo is not part of the structural profit; the results table says so.
