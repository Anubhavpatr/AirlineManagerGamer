# Decision log: Agent 2 (round 8 banking service and upstream changes, branch `feature/banking-service`)

The project owner pre-approved every option marked "(Recommended)". Each decision lists the
question, the options, what was chosen and why. The contract is
[`docs/next/round-8-research-loans-brief.md`](../next/round-8-research-loans-brief.md), sections B
and C (and A for the consumed `research.ResearchCompleted`); the binding designs are
[ADR 0027](../adr/0027-banking-context.md) (banking) and
[ADR 0028](../adr/0028-research-upstream-unlocks-and-discounts.md) (upstream changes).

## Plan

### Banking service (`services/banking-service`, port 8091, schema `banking`)

1. **Aggregates.** One aggregate root, `Loan`, with its child rows `installment` and `repayment`
   (each child carries the wallet `requestId` of one money request). A loan has at most **one**
   money request in flight (`pending_request_id`): the disbursement credit, one installment debit or
   one repayment debit. That single slot is what makes every amount consistent without more locks.
   Reference data `Bank` (seeded, read-only, no events) and two replicas that are not aggregates:
   `unlocked_bank` (from `research.ResearchCompleted` `BANK_UNLOCK` effects) and `game_clock`.
2. **Lock order** (documented in the Javadoc of every class that takes two locks):
   1. the player's advisory **xact** lock `banking.player:<playerId>` (taking a loan: the limit
      check across the player's loans of the bank and the "no defaulted loan" check across banks;
      a wallet answer that may default a loan; a repayment or shorten request), then
   2. the `loan` row `PESSIMISTIC_WRITE` (children are written only under it).
   Jobs take only loan rows (`FOR UPDATE SKIP LOCKED`), never the player lock, so no cycle exists:
   nobody takes the player lock while holding a loan row.
3. **Lock sites for the ADR 0019 inventory:** `LoanPersistenceAdapter.lockPlayer`
   (`banking.player:<playerId>`), `LoanSpringDataRepository.findByIdForUpdate`,
   `claimDueSkipLocked` + `findByIdForUpdateSkipLocked` (installment job),
   `findPaymentOverdueForUpdateSkipLocked` (payment timeout job),
   `GameClockPersistenceAdapter.lockForProjection` (`banking.game_clock:main`), the
   `unlocked_bank` insert (`INSERT … ON CONFLICT DO NOTHING`, PK backstop), the two job leases,
   the inbox. Jobs table rows: `banking.installments` (30 s) and `banking.payment-timeout` (15 s).
4. Skeleton as ARCHITECTURE.md section 12, domain with unit tests first, then application services
   with in-memory fakes, then adapters, the two jobs, wiring, docs, Testcontainers tests (written,
   run by CI).

### Upstream (brief section C), after the banking service compiles

5. Fleet `V7__aircraft_model_unlock.sql`, research listener, order guard, catalogue fields.
6. Operations `V2__study_discounts.sql`, research listener, discounted fee, response fields.
7. Wallet `CashFlowCategory`: `LOANS` and `RESEARCH`.
8. ADR 0028, ARCHITECTURE.md section 7 rows, contract tests.

## Decisions

| # | Question | Options | Chosen | Why |
|---|---|---|---|---|
| 1 | How are installment attempts numbered (a retry after a miss needs a fresh wallet request id, because the wallet de-duplicates by `requestId`)? | (a) one row per attempt, `n` increments on each attempt (Recommended); (b) one row per week with a retry counter in the request name | (a) | The brief's `loan:<loanId>:installment:<k>` stays exact; every attempt is its own row with its own outcome; the events' `installment` is that attempt number. |
| 2 | Can a loan have several money requests in flight (an installment and a repayment at once)? | (a) one at a time: `pending_*` slot, repay/shorten refused with `banking.payment_pending`, the job skips pending loans (Recommended); (b) several, reconciled on answer | (a) | Keeps every amount consistent without more locks; the brief already defines `banking.payment_pending`. |
| 3 | What counts as "outstanding" for a bank's limit? | (a) `remaining` of the player's non-closed loans at that bank, pending disbursements included (Recommended); (b) principal only | (a) | What the player owes the bank now, penalties included; a pending loan counts so two quick requests cannot both pass. |
| 4 | What happens to a `DEFAULTED` loan? | (a) no more automatic installments; the player may repay part or all; full repayment closes it (`LoanRepaid`) and lifts the block (Recommended); (b) frozen | (a) | The brief says a default blocks new loans "until repaid", so repaying must be possible. |
| 5 | Penalty rounding and the weekly payment after a miss? | (a) `floor(5 %)`, weekly payment unchanged, last installment pays the exact remainder (Recommended); (b) recompute weekly after every miss | (a) | Matches the brief literally; the remainder rule absorbs penalties at the end. |
| 6 | When the weeks run out but penalties remain? | (a) `weeksLeft` stays 1: the remainder is due next week (Recommended); (b) close with a debt | (a) | Nothing is forgiven silently; three misses still default. |
| 7 | Payment timeout per request kind? | (a) disbursement re-sent with the same id (≤ 5 times); installment `TIMED_OUT` without penalty, retried next game day; repayment `CANCELLED` (`banking.payment_timeout`); a late debit is refunded once with `loan.refund` (Recommended); (b) treat a timeout as a miss | (a) | A missing answer is not the player's fault; the refund pattern is the one network, fleet and operations use. `loan.refund` ends in `.refund`, so the wallet already counts it under refunds. |
| 8 | Does the quote check the lock state and the limit? | (a) no: bank, term and minimum only; the lock and limit are checked when taking (Recommended); (b) yes | (a) | The brief lists only arithmetic for the quote; it is a calculator with no side effects and no player state. |
| 9 | Error code for an unknown bank id, and for repaying/shortening a closed or pending-disbursement loan? | (a) add `banking.bank_not_found` (404) and `banking.loan_not_active` (409), additive (Recommended); (b) reuse `banking.invalid_amount` | (a) | Distinct, stable codes; additive to the frozen list. |
| 10 | Rate formula details | (a) FNV-1a 64 of `"<bankId>:<epochDay>"`, unsigned mod 10,001; mean of three days scaled by 30,000, floor (Recommended); (b) Java `hashCode` | (a) | Stable across JVMs and languages (a frontend could reproduce it); `String.hashCode` is too weak for adjacent days. |
| 11 | Which game instant schedules the next installment after a late payment? | (a) previous **scheduled** due + 1 game week (Recommended); (b) answer time + 1 week | (a) | A retry or a slow answer does not drift the weekly calendar. |
| 12 | Gateway routes live in Java (`GatewayProperties`, `WebClientConfig`, `ProxyController`, `ProxyControllerTest`), not only in the three ymls | (a) add the banking line in those Java files too (Recommended); (b) only the ymls | (a) | Without the Java line `/api/banking/**` is not routed; only additive lines, nothing else touched. |
| 13 | CI changes | (a) only the image matrix line: `./gradlew build` and `integrationTest` already run every module (Recommended); (b) add per-service jobs | (a) | The build and integration jobs are module-agnostic. |
| 14 | Lists newest first: tie-break | (a) `requested_at DESC, loan_id DESC` (Recommended) | (a) | Deterministic order. |
| 15 | A `ResearchCompleted` with a `null` entry inside `effects` | (a) drop null entries (Recommended); (b) fail to the DLT | (a) | The contract says consumers are tolerant; found by the unit test. |
