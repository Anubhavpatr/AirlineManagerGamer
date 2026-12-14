# ADR 0036: Payroll in the structural profit, loan term extension, wallet `staff` category

- Status: accepted
- Date: 2026-12-14
- Builds on: [ADR 0017](0017-operations-context.md) (daily results),
  [ADR 0025](0025-wallet-cash-flow.md) (cash-flow categories),
  [ADR 0027](0027-banking-context.md) (loans),
  [ADR 0031](0031-operations-banking-home-progression-upstream.md) (loan charges, structural profit,
  the open point on extension), [ADR 0035](0035-staff-context.md) (staff context).
- Contract: `docs/next/round-10-brief.md` Part 2, sections B1 to B3 (frozen).

## Context

**(source)** The structural profit is the previous day's flight income minus payroll and maintenance,
minus one seventh of each weekly charge. Round 9 subtracted the loan charges; staff now exists. A loan's
term can be extended in one-week steps without lowering the rate; round 8 built only shortening and ADR
0031 left extension open. The wallet shows every reason under a category; new staff reasons would fall
into `other`.

## Decision

### B1. Payroll in the structural profit (operations `V5__payroll.sql`)

- Operations replicates `staff.WorkforceChanged` v1 into `payroll_rate(player_id PK, daily_payroll,
  changed_at)`: the newer `changedAt` wins (missing or malformed: the envelope's `occurredAt`); first row
  `INSERT … ON CONFLICT DO NOTHING`, later changes under `PESSIMISTIC_WRITE`; inbox by `eventId`.
- At settlement the rate is a plain read, like the loan charges, and stored on the result:
  `daily_result.payroll` (default 0, so results settled before V5 have none).
- `structuralProfit = revenue − costs − loanCharges − payroll`. `profit` keeps its round 7 meaning, and the
  wallet movement of the settlement is unchanged: staff's own job pays the payroll.
- `DailyResultSettled`, `DailyResultUnpaid` and `GET /api/operations/results` days gain `payroll`.
- **Versioning: additive v1, not a breaking change.** `structuralProfit` was introduced as "the day's
  structural profit" (the number stars follow); consumers treat it as one opaque amount, and no consumer
  code or pact changes. ARCHITECTURE.md section 7 records its components per round.

### B2. Loan term extension (banking, no migration): offer extension, keep shortening

- `POST /api/banking/loans/{loanId}/extend { weeks }` → 200 with the loan detail (as `/shorten`).
- **(ours)** The rate keeps running on the extra weeks: `extra = ceil(remaining × annualRateBp × weeks /
  (52 × 10,000))` is added to `charges`, `total` and `remaining`; `weeksLeft += weeks`;
  `weeklyPayment = ceil(remaining / weeksLeft)`. `total = principal + charges` holds.
- Bounds: weeks ≥ 1 and `weeksLeft + weeks` ≤ the bank's longest offered term (`banking.invalid_term`
  400); an `ACTIVE` loan only (`banking.loan_not_active` 409); nothing pending
  (`banking.payment_pending` 409); someone else's or unknown loan `banking.loan_not_found` 404.
- Lock order as shorten: the player's advisory lock, then the loan row `PESSIMISTIC_WRITE`.
- `banking.LoanTermsChanged` v1 with the new reason `EXTEND`, recorded on every extension (remaining and
  weeks left always change). Additive: operations' loan-charge replica reads only the weekly payment and
  `changedAt`, and ignores the reason.

### B3. Wallet cash-flow category `staff`

`CashFlowCategory.STAFF` (code `staff`, just before `other`) for `staff.hiring` and `staff.payroll`;
`staff.refund` stays a refund. The summary's `byCategory` gains one entry; existing codes and order are
unchanged.

## Consequences

- Stars and the ranking now follow a structural profit that includes the payroll from the first day a
  player has staff. Days settled before V5, or before staff's first `WorkforceChanged` reached operations,
  carry no payroll.
- A player can lower the weekly payment by extending, paying more charges in total.
- Message pacts operations ← staff and wallet ← staff cover the new fields and reasons.
