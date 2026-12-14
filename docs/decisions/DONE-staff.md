# DONE: staff agent (round 10, branch `feature/staff`)

Brief: `docs/next/round-10-brief.md` Part 2 (A, B1 to B4). Decision log: [`agent-staff.md`](agent-staff.md)
(plan, lock orders, D1 to D15). API for the pact and UI agents: [`READY-staff-api.md`](READY-staff-api.md).
Nothing was pushed; `main` was not touched.

## What was built

| Commit | Content |
|---|---|
| `172ca00` | **A** new `staff-service` (port 8092, schema `staff`, `V1`): `Workforce` (jobs per hub, route and aircraft; agency, permanent and idle workers; daily payroll; hiring requests as children), `PayrollCursor` with `payroll_day` rows, `staffed_asset` replica with tombstones, `game_clock`; listeners for network hub and route, fleet aircraft, world and wallet events; jobs `staff.payroll` and `staff.hiring-timeout` (leases, `SKIP LOCKED` claims); HTTP `GET /api/staff`, `POST /api/staff/hiring`, `GET /api/staff/hiring/{id}`, `POST /api/staff/retirement`; topic `staff.workforce.events.v1` (`WorkforceChanged` v1). Wiring: settings, root build, compose, `.env.example`, gateway (Java, three ymls, test), CI image matrix and `STAFF_PAYROLL_INTERVAL=PT5S`, `scripts/local`, README. |
| `b798cfd` | **B2** banking: `POST /api/banking/loans/{loanId}/extend { weeks }`, `Loan.extend` (extra charges for the extra weeks, up to the bank's longest term), `LoanTermsChanged` reason `EXTEND`. No migration. |
| `f1a7ecc` | `READY-staff-api.md` (endpoints and errors as built). |
| `b53166b` | **B3** wallet: `CashFlowCategory.STAFF` (`staff.hiring`, `staff.payroll`; `staff.refund` stays a refund). |
| `348e811` | **B1** operations `V5__payroll.sql`: `payroll_rate` replica from `staff.WorkforceChanged`, `daily_result.payroll`, `structuralProfit = revenue − costs − loanCharges − payroll`, `payroll` on `DailyResultSettled`, `DailyResultUnpaid` and `GET /api/operations/results` (additive v1). |
| `e0d114c` | Banking extension tests (rounding, longest term, pending and inactive loans, event, web slice). |
| `9fe27ec`, `c9a712a` | Staff domain tests; use cases with in-memory fakes, listeners, outbox mapping, consumer error handling. |
| `7050eae` | Staff Testcontainers test (written, not run). |
| `23f736f` | **B4** message pacts (below) and their generated files. |
| `c30cd3b` | ADR 0035, ADR 0036, ARCHITECTURE sections 3 and 7 (context row, relationship, topic, catalogue, consumers, versioning note), ADR 0019 job and lock rows, feature inventory rows 12, 15, 36 and 45. |
| `0696a57` | Wallet summary unit tests expect the `staff` category. |

## Pact pairs (consumer ← provider: interactions)

| Consumer | Provider | Interactions | File |
|---|---|---|---|
| staff | network | `HubOpened v1`, `RouteOpened v1`, `RouteClosed v1` | `staff-service-network-service.json` |
| staff | fleet | `AircraftDelivered v1`, `AircraftSold v1` | `staff-service-fleet-service.json` |
| staff | world | `GameWorldStarted v1` | `staff-service-world-service.json` |
| staff | wallet | `WalletDebited v1`, `WalletDebitRejected v1`, `WalletCredited v1` | `staff-service-wallet-service.json` |
| wallet | staff | `DebitRequested v1: staff.hiring in CASH`, `DebitRequested v1: staff.payroll in CASH`, `CreditRequested v1: staff.refund in CASH` | `wallet-service-staff-service.json` |
| operations | staff | `WorkforceChanged v1` | `operations-service-staff-service.json` |

Provider verifications: `StaffMessagePactProviderTest` (new, four interactions); network, fleet, world and
wallet verify the new pairs with their existing `@PactVerifyProvider` methods (no provider code changed).
All green locally. No web (frontend) pacts were written (the Pact agent's part).

`pactConsumerTests` for staff, operations and wallet was run twice: the second run changed no pact
content (`git status contracts` clean after staging; pact-jvm writes CRLF on Windows, git normalises it).

## Verified locally

`./gradlew :services:staff-service:build :services:operations-service:build :services:banking-service:build
:services:wallet-service:build`: BUILD SUCCESSFUL (unit, web-slice, ArchUnit and pact-provider tests:
staff 104, operations 237, banking 116, wallet 188 tests, no failures). Also `:services:gateway-service:test`
and the provider tests of network, fleet and world.

## Not verified locally (needs CI)

Docker, Compose and Testcontainers were not run (standing rule). Written for CI:

- `StaffIntegrationTest`: staff through Kafka from network, fleet and wallet payloads (jobs, hiring,
  refund, payroll debit); two payroll runs pay each player-day once; `V1` is the only migration.
- `PayrollMigrationTest` (operations `V5` on existing results; `payroll_rate` constraints).
- `CashFlowIntegrationTest` (wallet, now 10 categories).
- The `contracts` CI job (drift check), the staff-service Docker image, compose start-up and the
  gateway route in the e2e smoke test (the integrator extends `scripts/e2e-smoke.sh`).

## Deviations, with reasons

- **Existing wallet tests edited** (D14): `CashFlowIntegrationTest`, `CashFlowControllerTest`,
  `CashFlowSummaryTest` now expect the 10th category `staff`; B3 makes the old count wrong.
- **Result events keep their old constructors** (D13): the new trailing `payroll` defaults to 0 there, so
  callers and tests written before B1 compile unchanged.
- **`LoanTermsChanged(EXTEND)` on every extension** (D11), unlike `SHORTEN`/`REPAYMENT`, which publish only
  when the weekly payment changes: remaining and weeks left always change.
- **Hiring requests are children of `Workforce`** (D1), not their own aggregate, to keep one aggregate per
  transaction when a debit answer hires.
- **No payroll timeout** (D8) and **no penalty for unpaid payroll** in round 10: a refused day is carried
  into the next day's debit.
- **Wage changes apply at the next workforce change** (D6); a configuration change alone publishes nothing.
