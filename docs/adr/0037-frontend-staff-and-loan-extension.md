# ADR 0037: Frontend staff, loan term extension, payroll column and the staff category

- Status: accepted
- Date: 2026-12-14
- Builds on: ADR 0010 (polling rule), ADR 0013 / 0022 / 0024 (frontend conventions, operations),
  ADR 0029 (frontend research and bank), ADR 0032 (frontend progression), the round 10 brief
  (`docs/next/round-10-brief.md`: the Frontend rule of the acceptance criteria, Part 2 A "HTTP API",
  B1, B2, B3 and Part 3). Backend: ADR 0035 (staff context) and 0036 (payroll, extension, wallet
  category), written in parallel by the staff agent. Pacts: ADR 0034 (the Pact agent writes the `web`
  pacts for these endpoints and calls the api functions named here).
- Decision log: `docs/decisions/agent-staffui.md`.

## Purpose

Round 10 brings staff: every hub, route and aircraft brings agency workers, who are expensive;
the player can hire them permanently for a one-off cost and retire idle staff. The payroll enters
the structural profit, the bank lets a loan run longer, and the wallet gains a `staff` cash-flow
category. The web app gets `/staff`, an "Extend the term" control on `/bank`, a payroll column in
the operations results, and the `staff` label. It was built against the frozen API tables while
staff-service and the banking change were written; every api call is mocked in tests.

## Decisions

1. **A new slice `features/staff`, same shape as the others.** `api/staffApi.ts` (plain exported
   functions `getStaff`, `hireStaff`, `getHiring`, `retireStaff`; `StaffSchema`, `HiringSchema`,
   `STAFF_ERRORS`), `model/queryKeys.ts` (`staffKeys`: `all`, `overview()`, `hiring.poll(id)`;
   `staffMutations`: `hire`, `retire`), plain rules in `model/workforce.ts`, words in
   `model/messages.ts`, one hook `model/useStaff.ts`, and `StaffPage` with `WorkforcePanel`,
   `HireForm`, `RetireForm`. Dock link "Staff", `paths.staff = "/staff"`.
2. **Parsing.** New endpoints are parsed as the brief freezes them; the blocks the brief does not
   type field by field are tolerant: `wages` and `byAsset` `.optional()` (each three whole numbers,
   `byAsset` as jobs per asset kind), `pendingHiring` `.nullable().optional()`. The hiring status
   is an enum of the four frozen values. `payroll` on a daily result is `.nullable().optional()`.
3. **Hiring is a saga, polled by the one rule.** The 202 seeds `usePollUntilSettled` on
   `GET /api/staff/hiring/{requestId}`; the stop condition is "status is not `PAYMENT_PENDING`".
   A hiring found in `pendingHiring` (reload, another tab) is followed the same way. On a final
   status the read model, Home and the wallet are invalidated. Each final status has its own words:
   HIRED (status), REJECTED and TIMED_OUT (alert; a late debit is refunded). A client poll timeout
   shows "Still processing" with "Check again", as the bank and the Lab do.
4. **Retirement is synchronous.** The 200 carries the read model: written with `setQueryData`, Home
   invalidated. A 409 (`not_enough_agency_workers`, `hiring_pending`, `not_enough_idle_workers`)
   re-reads the read model, because the numbers on screen are stale.
5. **Rules as plain tested functions.** "Saved per day if all were permanent" =
   `agency × (agencyPerDay − permanentPerDay)`, never below 0 (idle permanent staff are paid either
   way); the agency share of the payroll; hire bounds 1..agency (and not while a hiring is pending);
   retire bounds 1..idle; cost `workers × hiringCost`; the empty workforce (all zeros).
6. **Hire control:** one value set by a labelled number field and a labelled slider, the one-off cost
   and the daily saving in the field's hint (`aria-live`), and the shared modal `Dialog` to confirm.
   **Retire control:** a number field, disabled with the reason at 0 idle. **Empty state:** "No staff
   yet" with links to Hubs, Network and Fleet.
7. **Loan extension (B2).** `extendLoan(loanId, weeks)` → `LoanSchema`; `LoanAction` gains `extend`
   and `useLoans` an `extend` returning the loan, so the notice shows the server's extra charges
   (`charges` after − before) and new weekly payment. The button sits beside "Shorten the term" on
   ACTIVE loans, disabled (with the reason as its description) while a payment is pending. Bounds
   1..`max(bank.termsWeeks) − weeksLeft`; the preview uses the backend's rule
   (`ceil(remaining × annualRateBp × weeks / 520,000)`, `ceil((remaining + extra) / (weeksLeft + weeks))`).
   The four errors have extension-specific words (`invalid_term` here means "out of range", the
   loan form keeps its own words); a 409 re-reads the loan; a 404 removes it, closes the dialog and
   says why on the page. After a 200 the list, the loan's detail, the banks and the wallet are
   invalidated (shared with shorten).
8. **Payroll column (B1).** "Payroll" appears in the results when any day carries a non-null
   `payroll`, independent of the round 9 columns; a day without shows "—". Under the table:
   "Structural profit is the day's revenue minus costs, loan charges and payroll."
9. **Cash-flow `staff` label (B3).** No cash-flow page exists yet (ADR 0025 left it as a follow-up).
   `features/wallet/model/cashFlow.ts` holds the category enum (unknown → `other` with `.catch`) and
   one label per category, `staff` → "Staff", for the page when it comes.
10. **Accessibility.** Every input has a label (the slider its own, with `aria-valuetext`); every
    button names its action; status lines are `role="status"`, failures `role="alert"`; forms are
    named; the confirm dialogs are the shared modal (focus moved inside, trapped, Esc closes).

## Consequences

- The app works against a round 9 backend: `/staff` shows its load error with "Try again", the
  extension answers 404 and says the loan could not be found, and the payroll column stays hidden.
- The Pact agent's `web-staff-service.json` and the extension interaction call the api functions of
  decision 1 and 7 and are parsed by these schemas; a disagreement fails the pact run, not the app.
- Home has no staff field this round; a hire or retirement still invalidates `homeKeys.all` (cash and
  any later staff figure).
