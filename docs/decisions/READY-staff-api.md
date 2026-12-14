# READY: staff API and loan extension (round 10, Part 2)

On branch `feature/staff`. The Pact agent can merge this branch and write the `web` pacts and provider states
for these endpoints. All responses are JSON; errors are RFC 9457 `ProblemDetail` with the stable code in
`code`. The player comes from the JWT `sub`. Gateway: `/api/staff/**` → staff-service (port 8092).

## staff-service (`StaffController`, `com.airlinemanager.staff.adapter.in.web`)

| Method | Path | Body | Result |
|---|---|---|---|
| `GET` | `/api/staff` | | `200` staff body (below) |
| `POST` | `/api/staff/hiring` | `{ "workers": int }` | `202 { requestId, workers, cost, status: "PAYMENT_PENDING" }` |
| `GET` | `/api/staff/hiring/{requestId}` | | `200 { requestId, workers, cost, status }`, status `PAYMENT_PENDING` \| `HIRED` \| `REJECTED` \| `TIMED_OUT` |
| `POST` | `/api/staff/retirement` | `{ "workers": int }` | `200` staff body |

Staff body:

```json
{
  "jobs": 37, "agencyWorkers": 27, "permanentWorkers": 10, "idleWorkers": 0, "dailyPayroll": 3840,
  "wages": { "agencyPerDay": 120, "permanentPerDay": 60, "hiringCost": 300 },
  "byAsset": { "hubs": 25, "routes": 6, "aircraft": 6 },
  "pendingHiring": { "requestId": "uuid", "workers": 10, "cost": 3000 }
}
```

- `byAsset`: **jobs** per asset kind (not asset counts). `pendingHiring`: `null` when none.
- Before the first asset: every number 0, `wages` the configured ones, `pendingHiring: null`.

Errors:

| Code | Status | When |
|---|---|---|
| `staff.invalid_workers` | 400 | `workers` missing, `null` or below 1 (hiring and retirement) |
| `staff.not_enough_agency_workers` | 409 | hiring more than the agency workers (also before the first asset) |
| `staff.hiring_pending` | 409 | a hiring of the player still waits for the wallet |
| `staff.hiring_not_found` | 404 | unknown, another player's or malformed `requestId` |
| `staff.not_enough_idle_workers` | 409 | retiring more than the idle staff (also with none idle) |
| `request.invalid` | 400 | unreadable JSON body |
| `system.busy` | 503 + `Retry-After: 1` | database lock timeout |

Ports to stub in a `@WebMvcTest(StaffController.class)` provider test (`@MockBean`):
`GetWorkforceQuery` (`workforce(PlayerId)` → `WorkforceView`, `hiring(PlayerId, UUID)` → `HiringRequest`),
`HireStaffUseCase` (`hire(PlayerId, Integer)` → `HiringRequest`), `RetireStaffUseCase`
(`retire(PlayerId, Integer)` → `WorkforceView`). Build values with `WorkforceView.empty(Wages.defaults())`,
`new WorkforceView(...)` and `HiringRequest.restore(...)`. Security: `@Import(SecurityConfig.class)`.
See `StaffControllerTest`.

## banking-service: loan term extension (`BankingController`)

| Method | Path | Body | Result |
|---|---|---|---|
| `POST` | `/api/banking/loans/{loanId}/extend` | `{ "weeks": int }` | `200` loan detail body (same as `/shorten`) |

Errors: `banking.loan_not_active` 409, `banking.payment_pending` 409, `banking.invalid_term` 400 (weeks < 1 or
weeks left + weeks beyond the bank's longest term), `banking.loan_not_found` 404 (unknown, another player's,
malformed id), `request.invalid` 400 (`weeks` missing). New `@MockBean`: `ExtendLoanUseCase`
(`extend(PlayerId, LoanId, int)` → `Loan`).
