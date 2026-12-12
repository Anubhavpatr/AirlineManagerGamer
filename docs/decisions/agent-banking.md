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
