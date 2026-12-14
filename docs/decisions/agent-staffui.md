# Decision log: frontend agent, round 10 (staff UI, loan extension, payroll column)

Branch `feature/staff-ui`. Frozen contract: `docs/next/round-10-brief.md` (Part 2 A "HTTP API", B1,
B2, B3; Part 3). ADR: `docs/adr/0037-frontend-staff-and-loan-extension.md`. Standing rule: never ask
the user; every (Recommended) option taken; each decision logged here.

## Plan

1. `features/staff` slice in the shape of `banking` / `research`:
   - `api/staffApi.ts`: zod schemas `StaffSchema` (GET /api/staff and the retirement 200),
     `HiringSchema` (202 of POST /hiring and GET /hiring/{id}), `STAFF_ERRORS`; plain exported
     functions `getStaff`, `hireStaff`, `getHiring`, `retireStaff` (the Pact agent calls them).
   - `model/queryKeys.ts`: `staffKeys` (one object: `all`, `overview()`, `hiring.poll(id)`) and
     `staffMutations` (`hire`, `retire`).
   - `model/workforce.ts`: plain rules: `savedPerDayIfAllPermanent`, `agencyShareOfPayroll`,
     `hireDraftError` / `retireDraftError`, `hiringCost`, `isHiringSettled`, status words, empty state.
   - `model/messages.ts`: the five `staff.*` codes in words.
   - `model/useStaff.ts`: overview query, hire mutation (202, then `usePollUntilSettled` on
     `GET /hiring/{id}` until HIRED / REJECTED / TIMED_OUT), the pending hiring of the read model
     followed on reload, retire mutation (200 written to the cache). Invalidation: staff read model,
     Home, and the wallet (the hiring moves cash).
   - `ui/StaffPage.tsx` (owns the hooks), `ui/WorkforcePanel.tsx`, `ui/HireForm.tsx`,
     `ui/RetireForm.tsx`; `testing/fixtures.ts`.
   - Dock link "Staff", `paths.staff = "/staff"`, route in `App.tsx`.
2. `/bank`: `extendLoan` in `bankingApi.ts` (200 → `LoanSchema`), `BANKING_ERRORS.loanNotActive`,
   `maxExtendWeeks` / `extendedWeeklyPayment` / `extensionCharges` rules, `ExtendForm` dialog,
   "Extend the term" button beside "Shorten the term", `LoanAction` kind `extend` in `useLoans`.
3. Operations: `payroll` on `DailyResultSchema` (`.nullable().optional()`), a Payroll column when
   any day carries it, an explanation line for the structural profit.
4. Wallet: `model/cashFlow.ts` with `CASH_FLOW_CATEGORY_LABELS` (including `staff`) and
   `cashFlowCategoryLabel`; no cash-flow screen exists yet (deferred since round 7).
5. Tests, ARCHITECTURE section 6 tree, ADR 0037, DONE file last.

## Decisions

1. **`byAsset` is jobs per asset kind, three numbers.** The brief writes `byAsset: { hubs, routes,
   aircraft }` without types; the page shows "jobs by asset kind", so each is a whole count of jobs
   (>= 0). Parsed as `z.number().int().min(0)`; the whole `byAsset` block is `.optional()` so a
   backend that leaves it out still parses (the page then hides the breakdown).
2. **New endpoints parsed as frozen; `wages` and `pendingHiring` tolerant.** `jobs`, the three
   counts and `dailyPayroll` are required (the table names them). `wages` is `.optional()` (the page
   falls back to "unknown" cost and hides the saving); `pendingHiring` is `.nullable().optional()`
   (brief: `null` before the first asset). `status` of a hiring is an enum of the four frozen values.
3. **"Saved per day if all were permanent"** = `agency × (agencyPerDay − permanentPerDay)`, never
   below 0. Hiring converts agency workers: payroll falls from `agency × agencyPerDay` to
   `agency × permanentPerDay`. Idle permanent staff are unaffected. Plain function, tested at 0
   agency, all agency and with idle staff.
4. **Hire control: number input plus range slider, one value.** 1..agency; the cost shown is
   `workers × wages.hiringCost` (the 202 then gives the server's `cost`, which is what the status
   line shows). Confirm dialog (`shared/ui/Dialog`) before the POST. Disabled with a reason when
   agency is 0, a hiring is pending, or a hire is in flight.
5. **Polling.** `usePollUntilSettled` on `staffKeys.hiring.poll(id)`, stop when status is not
   `PAYMENT_PENDING`. The 202 seeds the poll; on reload, `pendingHiring` seeds it (status
   `PAYMENT_PENDING`). On a final status: the overview and Home are invalidated, plus the wallet
   when HIRED (cash left) — a REJECTED or TIMED_OUT hiring still invalidates the wallet, because a
   late debit is refunded. A client-side poll timeout shows "still processing" with "Check again",
   as the bank and Lab do. Messages per final status: HIRED "n workers are now permanent staff.",
   REJECTED "not enough cash, nothing changed", TIMED_OUT "the payment took too long; nothing
   changed, any late payment is refunded".
6. **Retire** is 200 with the overview body: written to `staffKeys.overview()` with `setQueryData`,
   Home invalidated (no wallet: retiring is free). Control 1..idle; at 0 idle the button is disabled
   with a hint.
7. **Invalidation after hire or retire:** `staffKeys.all` and `homeKeys.all` (brief Part 3). Home has
   no staff field this round but the brief says so, and the dashboard's cash changes.
8. **Errors:** a 409 `staff.hiring_pending` or `staff.not_enough_agency_workers` /
   `staff.not_enough_idle_workers` re-reads the overview (the numbers on screen are stale).
   `staff.hiring_not_found` on a poll: the poll's read rejects; the next interval tries again until
   the timeout (the shared rule). The hook stops following it once the overview no longer lists it.
9. **Empty state:** all of `jobs`, `agency`, `permanent`, `idle` 0 → "No staff yet" with links to
   Hubs, Network and Fleet (every asset brings agency workers).
10. **Extend control** (B2): shown on ACTIVE loans beside "Shorten the term"; disabled while a
    payment is pending (`paymentPending` or the loan's poll is running) with the reason as title.
    Bounds 1..`longest term of the loan's bank − weeksLeft`. The bank's longest term is
    `max(bank.termsWeeks)`; unknown bank or `weeksLeft` → the dialog says it cannot be extended now.
    Preview by the backend's rule: extra charges `ceil(remaining × annualRateBp × weeks / 520,000)`,
    new weekly payment `ceil((remaining + extra) / (weeksLeft + weeks))`; after the 200 the notice
    shows the server's figures (extra charges = new `charges` − old `charges`, new weekly payment).
11. **Extend invalidates** the loan list and that loan's detail (same `invalidateAfterChange` as
    shorten, which also re-reads banks and the wallet; harmless). `banking.loan_not_active` gets
    words and re-reads the list.
12. **Payroll column:** `payroll` on `DailyResultSchema` `.nullable().optional()`. The column shows
    when any day carries a non-null `payroll` (independent of the round 9 columns). The structural
    profit hint under the table: "Structural profit is revenue minus costs, loan charges and
    payroll." shown when the structural columns are.
13. **Cash-flow category labels:** no cash-flow page exists in the frontend (ADR 0025 left it as a
    follow-up). The labels for every category of `CashFlowCategory` (flights … research, staff,
    other) live in `features/wallet/model/cashFlow.ts` with an `.catch("other")` zod enum, ready for
    the page; `staff` → "Staff". Tested.
14. **No new dependencies** (package.json belongs to the Pact agent). Tests use `fireEvent` as the
    existing ones do.
15. **Extend 404:** `banking.loan_not_found` removes the loan from the list (existing `useLoans`
    rule), so the dialog cannot stay open: it closes and the words show as the page notice. The
    other three errors stay in the dialog.
16. **`invalid_term` has two meanings:** the loan form keeps "This bank does not offer that term";
    the extension uses `extendErrorMessage` ("extend by at least 1 week and no longer than the bank's
    longest term"), so an existing test and wording do not change.
17. **Commit note:** the cash-flow labels (`features/wallet/model/cashFlow.ts` and its test) went
    into the commit "payroll column and structural profit note"; no history rewrite (unpushed, but
    new commits are preferred).

## Verification

- `npm ci` ; `npm test` (82 files, 815 tests green) ; `npm run build` (tsc + vite, green; the
  existing > 500 kB chunk warning is unchanged).
