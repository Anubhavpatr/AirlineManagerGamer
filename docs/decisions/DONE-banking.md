# DONE: banking (round 8), what is on main per service

Contract: `docs/next/round-8-research-loans-brief.md` section B. ADRs:
[0027](../adr/0027-banking-context.md) (context), [0028](../adr/0028-research-upstream-unlocks-and-discounts.md)
(wallet categories), [0029](../adr/0029-frontend-research-and-bank.md) (frontend). Decisions:
`agent-banking.md` (15 decisions), `agent-finish.md`.

| Service | What it does for banking |
|---|---|
| banking-service (port 8091, schema `banking`, `V1__create_banking.sql`) | Five banks seeded (some opened by research); daily rate per bank between min and max (FNV-1a, last 7 days shown); quote; take a loan (limit per bank, blocked while defaulted) → disbursement saga; weekly installments on game time with 5 % penalty per miss and default after three; partial and full repayment; shortening without lowering the rate; payment timeout with late-debit refund (`loan.refund`); publishes `LoanDisbursed`, `LoanInstallmentPaid`, `LoanInstallmentMissed`, `LoanRepaid`, `LoanDefaulted` on `banking.loan.events.v1`; consumes `ResearchCompleted` (`BANK_UNLOCK`), `GameWorldStarted`, wallet answers; jobs `banking.installments`, `banking.payment-timeout` |
| HTTP | `/api/banking/banks`, `/quote`, `/loans` (take, list, get), `/loans/{id}/repayments`, `/repay-all`, `/shorten` |
| gateway-service | `/api/banking/**` → banking-service (ymls and Java routes) |
| wallet-service | cash-flow category `loans`: `loan.disbursement`, `loan.installment`, `loan.repayment`, `loan.refund` (added by the finisher) |
| frontend | `/bank` (rate gauge, 7-day sparkline, locked banks link to `/research`, loan form with live quote, repay, repay all, shorten preview, default warning) |
| compose, CI, scripts, `.env.example`, README, ARCHITECTURE, ADR 0019 | wired and documented by the banking branch |

Tests on main: unit, application, web-slice, listener contract (null effect entries tolerated) and
ArchUnit; `LoansIntegrationTest` (Testcontainers, 6 tests) runs in CI. The finisher found no gap in
banking (Step 1, table (c)).
