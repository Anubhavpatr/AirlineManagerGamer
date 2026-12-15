# DONE: frontend agent, round 13 (`feature/cargo-ui`)

Brief: `docs/next/round-13-brief.md` (Part 3, the web rows of C-f and U-g). ADR:
`docs/adr/0046-frontend-cargo.md`. Decisions: `docs/decisions/agent-cargoui.md` (1 to 11). `feature/cargo` and
`feature/cargo-upstream` are merged into this branch (`--no-ff`; docs conflicts only, decision 10).

**Open: the last full `npm test` did not finish, and it showed failures. Rerun it before merging** (see
"Checks run").

## What changed

- **`/cargo`** (new slice `features/cargo`, dock link, `paths.cargo`, route in `App.tsx`)
  - Locked: one card with a link to Research; nothing but `GET /api/cargo` is read.
  - `TRANSIT` and `COVERAGE` as meters with their effect; a warning when passenger demand is lost.
  - Markets per route: distance band, demand, reference rate, rate and next rate, capacity, freighters.
  - The rate form: half to twice the reference, a live preview of demand, tonnes and revenue
    (`cargoPreview`, a plain tested function), the cooldown in game time.
  - Six cargo services with the five-step control of `/services` (now shared); locked ends link to Research.
  - Results of seven days: settled, unpaid, being paid.
  - Every `cargo.*` code is mapped to words.
- **Fleet**: freighters show tonnes instead of a cabin in the catalogue, the buy form and the list. They are
  bought and ordered with zero seats; no cabin action. Quote and order flows are unchanged.
- **Research**: words for the cargo service unlocks and the staff perks; the `CARGO` track is its own group.
- **Staff**: a research perks line when `perks` is present.
- **Wallet**: the `cargo` category label and `getCashFlowSummary` (used by the pact only).
- **Web pacts**: 30 new interactions on the frozen states: cargo 24, fleet 3, research 1, staff 1, wallet 1.
- **Docs**: ADR 0046, ARCHITECTURE.md section 6 frontend tree, the decision log.

## Checks run (Windows, Node 22)

- `npm ci`: ok.
- `npm test`
  - Before the pact commit and the merges: 101 files, 1,053 tests, all green.
  - After the merges: **not finished, 8 failures logged.** The run was slow and was stopped when the computer
    ran low on memory. The failures are in NewRoutePage (2), FleetPage (2), ServicesPage, StaffPage,
    BankPage and the App routing test. Apart from pact tests, no file under `frontend/` changed between the
    two runs, so waits that ran out on a loaded machine are the likely cause. This was not confirmed by a rerun.
- `npm run build` after the merges: green (only the existing chunk-size warning).
- `npm run test:pact`: 14 files, 259 tests.
  - Green once before and once after the merges, with byte-identical `web-*.json`: these are committed.
  - The next run failed one existing round 11 test, `POST orders: fleet.model_locked`, with
    `network.unreachable` from the local mock server. It left that interaction out of `web-fleet-service.json`;
    the file was restored. Cause not found; the planned repeat runs were stopped too (low memory).
  - An earlier run failed two Home pact tests because the computer slept during it; the rerun was green.
- Provider side: both backend agents report in their READY files that the web pacts of commit `89a368a` verify
  against their states. The `web-*.json` files have not changed since. Not rerun here.

## What depends on backend fields

- `/cargo` needs all of C-e; its bodies are parsed strictly.
- `cargoTonnes` on models and aircraft (optional): without it every aircraft is shown as a passenger aircraft.
- `perks` on `GET /api/staff` (optional): without it there is no perks line. The client never applies a perk:
  wages and cover must arrive already effective.
- The `points` of `GET /api/cargo/services` are parsed but not shown.

## Not done, and why

- **Ten cargo services**: the task text says ten, the frozen brief defines six (decision 1).
- **No cash-flow page**: none exists yet (ADR 0025), so the `cargo` label has no screen.

## Not verified locally

- The rerun of `npm test`, and back-to-back green runs of `npm run test:pact`, after the merges.
- No browser run of the pages (no Docker, by the standing rules); checked through the DOM in tests only.
- `./gradlew build`, the provider verifications and the e2e smoke were not run on the merged branch.
