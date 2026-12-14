# DONE: frontend agent, round 10 (staff UI, loan extension, payroll column, staff label)

Branch `feature/staff-ui`, built from `main` against `docs/next/round-10-brief.md` (Part 2 A, B1,
B2, B3; Part 3). Decision log: `docs/decisions/agent-staffui.md`. ADR:
`docs/adr/0037-frontend-staff-and-loan-extension.md`. Not pushed.

## What changed (all under `frontend/web/src` unless noted)

- **`/staff`** (`features/staff`, new): `api/staffApi.ts` (`getStaff`, `hireStaff`, `getHiring`,
  `retireStaff`; zod `StaffSchema`, `HiringSchema`; `STAFF_ERRORS`), `staffKeys` /
  `staffMutations`, plain rules (`workforce.ts`), words for the five `staff.*` codes, `useStaff`
  (hire 202 → `usePollUntilSettled` on `GET /hiring/{id}` until HIRED / REJECTED / TIMED_OUT,
  `pendingHiring` followed after a reload, retire 200 written to the cache; staff, Home and wallet
  invalidated), `StaffPage`, `WorkforcePanel`, `HireForm` (number + slider, cost, saving, confirm
  dialog), `RetireForm` (1..idle, disabled at 0), empty state before the first asset. Dock link
  "Staff", `paths.staff`, route in `App.tsx`, a few `staff-*` CSS rules in `app/styles.css`.
- **`/bank`:** `extendLoan` (POST `/banking/loans/{id}/extend` → `LoanSchema`),
  `BANKING_ERRORS.loanNotActive`, rules `longestTermWeeks`, `maxExtendWeeks`, `extensionCharges`,
  `extendedWeeklyPayment`, `extendBlockedReason`, extension words, `ExtendForm` dialog, "Extend the
  term" beside "Shorten the term" (ACTIVE only, disabled while a payment is pending),
  `useLoans.extend`; the notice shows the server's extra charges and new weekly payment.
- **Operations:** `payroll` on `DailyResultSchema` (`.nullable().optional()`), a "Payroll" column
  when any day carries it, the note "Structural profit is the day's revenue minus costs, loan charges
  and payroll …" under the table when structural figures or payroll are shown.
- **Wallet:** `features/wallet/model/cashFlow.ts`: category enum (unknown → `other`) and labels,
  `staff` → "Staff".
- **Docs:** ADR 0037, ARCHITECTURE.md section 6 frontend tree (routes, dock, banking, wallet,
  operations, new `staff/` subtree), decision log.

## Tests

New: `staff/api/schemas.test.ts` (valid, invalid, null and absent `pendingHiring`, absent
`wages`/`byAsset`, every status, the api paths and bodies), `staff/model/rules.test.ts` (saving at 0
agency and all agency, share, hire and retire bounds, statuses, messages),
`staff/ui/StaffPage.test.tsx` (counts, by asset, empty state, tolerant render, load error; hiring
polled to HIRED / REJECTED / TIMED_OUT with the stop condition and invalidations; lock while
pending; pending on reload; "Still processing" + "Check again"; three hire errors; retire bounds,
200 and its error), `banking/model/extend.test.ts`, `banking/ui/BankPage.round10.test.tsx`
(bounds, preview, server figures, invalidation, longest-term case, disabled while pending, the four
errors), `operations/ui/ResultsTable.round10.test.tsx` (schema present / null / absent / invalid;
column present and absent), `wallet/model/cashFlow.test.ts`, `app/App.round10.test.tsx` (dock →
`/staff`).

Run in `frontend/web`: `npm ci` ; `npm test` → 82 files, 815 tests green ; `npm run build` → green
(the existing > 500 kB chunk warning is unchanged).

## Depends on backend fields (staff agent, feature/staff)

- `GET /api/staff`: `jobs`, `agencyWorkers`, `permanentWorkers`, `idleWorkers`, `dailyPayroll`
  required; `wages {agencyPerDay, permanentPerDay, hiringCost}`, `byAsset {hubs, routes, aircraft}`
  (read as **jobs** per asset kind, decision 1) and `pendingHiring` tolerated when absent.
- `POST /api/staff/hiring` 202 and `GET /api/staff/hiring/{id}`: `requestId`, `workers`, `cost`,
  `status` (the four frozen values; any other fails the schema).
- `POST /api/staff/retirement` 200 with the `GET /api/staff` body.
- `POST /api/banking/loans/{id}/extend` 200 with the loan detail body (`charges`, `weeklyPayment`,
  `weeksLeft`, `remaining` read).
- `GET /api/operations/results` days' `payroll` (optional, nullable).
- Error codes: the five `staff.*` and `banking.loan_not_active`, `banking.payment_pending`,
  `banking.invalid_term`, `banking.loan_not_found` as ProblemDetail `code`.

## Not done, and why

- **No cash-flow page.** It does not exist yet (ADR 0025 follow-up, not in this brief); the `staff`
  label is ready in `wallet/model/cashFlow.ts` for it.
- **No pact files** (the Pact agent writes `web-staff-service.json` and the extend interaction; the
  api functions above are the ones to call).
- **Home shows nothing about staff** (out of scope: "Home changes"); hire and retire still
  invalidate `homeKeys.all`.

## Not verified locally

- Against the real staff-service and banking `extend` (built in parallel; no docker run, per the
  standing rules). Only mocked api calls were exercised.
- The look of `/staff` in a browser (CSS added in the existing style; not rendered visually).
