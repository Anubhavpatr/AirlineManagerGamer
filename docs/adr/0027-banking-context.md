# ADR 0027: Banking context (banks, daily rates, loans and weekly installments)

- Status: accepted
- Date: 2026-12-13
- Builds on: [ADR 0001](0001-pessimistic-locking.md) (pessimistic locking),
  [ADR 0006](0006-wallet-credit-debit.md) (wallet requests and answers),
  [ADR 0018](0018-outbox-relay-mini-transactions.md) and
  [ADR 0019](0019-database-coordination-and-job-leases.md) (job leases, `SKIP LOCKED` claims, no
  remote call in a transaction), [ADR 0017](0017-operations-context.md) (game clock replica, payment
  timeout job).
- Contract: `docs/next/round-8-research-loans-brief.md` section B (frozen).
- Decision log: `docs/decisions/agent-banking.md`.

Every rule is marked **(source)** when the source game describes it and **(ours)** when it is our
design.

## Context

**(source)** The player can borrow from banks. Some banks are open from the start, others open with
research. Each bank's rate changes every day between a minimum and a maximum, and the app shows
the last 7 days. A longer term raises the rate. Charges are added to the amount, and the total
divided by the term is the weekly payment. A loan can be repaid in part (the weekly payment goes
down) or in full, and its term can be shortened week by week without lowering the rate.

The game has no banking yet. Money moves only through the Wallet context's commands (ADR 0006),
and the General research track (research-service, round 8) unlocks banks with `BANK_UNLOCK`
effects on `research.ResearchCompleted`.

## Decision

### 1. A new bounded context and service

`banking-service` (port 8091, schema `banking`, consumer group `banking-service`), laid out like the
other services (ARCHITECTURE.md section 4). It owns:

- `bank`: reference data, five rows seeded by `V1__create_banking.sql`, read-only (`@Immutable`).
- `loan` with child rows `installment` and `repayment`: the `Loan` aggregate.
- Replicas: `unlocked_bank` (from `ResearchCompleted`) and `game_clock` (from `GameWorldStarted`).
- `outbox_event` (with the relay columns of ADR 0018), `processed_event`, `job_lease`.

It never reads another service's tables and calls no other service over HTTP.

### 2. Banks (ours)

| bankId | Opens with | Max outstanding | Terms (weeks) | Annual rate band |
|---|---|---|---|---|
| `MINIBANK` | start (source: a starter bank) | 2,000,000 | 4, 8, 12 | 800–1600 bp |
| `HARBOUR` | `GEN-BANK-1` | 8,000,000 | 4, 8, 12, 26 | 600–1300 bp |
| `NORTHLINE` | `GEN-BANK-2` | 25,000,000 | 8, 12, 26, 52 | 500–1100 bp |
| `SUMMIT` | `GEN-BANK-3` | 80,000,000 | 8, 12, 26, 52 | 450–950 bp |
| `ATLAS` | `GEN-BANK-4` | 250,000,000 | 12, 26, 52, 104 | 400–800 bp |

A bank is unlocked for a player when it is the starter bank or a `BANK_UNLOCK` effect for it has
arrived. Rates are in basis points (1 % = 100 bp); money is whole CASH.

### 3. Formulas

All loan time is **game time** from the stored game clock: a game week is 10,080 game minutes, a
game day 1,440; the rate of the day uses the UTC date of game time.

- **Daily rate (ours, source: changes daily within a band).**
  `h(bank, d)` = FNV-1a 64 of `"<bankId>:<epochDay>"`, unsigned, mod 10,001 (0..10,000).
  `rateBp(bank, d) = min + floor((max − min) × (h(d−1) + h(d) + h(d+1)) / 30,000)`.
  Pure: identical on every replica, nothing stored; the 7-day history is the same function for the
  7 days ending today, oldest first. Two of three hashes are shared between neighbouring days, so
  the rate moves smoothly.
- **Loan rate (ours, source: a longer term raises the rate).**
  `loanRateBp = min(dailyRateBp + 20 × max(0, termWeeks − 4), maxBp + 400)`.
- **Charges, total, weekly payment (ours, source: charges added, total / term).**
  `charges = floor(principal × loanRateBp × termWeeks / (10,000 × 52))`,
  `total = principal + charges`, `weeklyPayment = ceil(total / termWeeks)`.
  Example: 100,000 over 8 weeks at a daily 1000 bp → 1080 bp, charges 1,661, total 101,661,
  weekly 12,708; the eighth installment pays the exact remainder 12,705.
- **Limits (ours).** Minimum principal 10,000; the term must be one the bank offers;
  `outstanding(bank) + principal <= maxOutstanding`, where outstanding is the `remaining` of the
  player's loans at that bank that are not `CLOSED` (a pending disbursement counts). No new loan
  while the player has a `DEFAULTED` loan.
- **Missed installment (ours).** Penalty `floor(5 % × amount)` added to `remaining`; retried one game
  day later; the weekly payment is unchanged; three misses in a row → `DEFAULTED`.
- **Repayment (ours, source: partial lowers the weekly payment, full closes).**
  `remaining −= amount`, then `weeklyPayment = ceil(remaining / weeksLeft)`. `repay-all` pays the
  exact remainder.
- **Shorten (ours, source: one-week steps, same rate).** `weeksLeft −= weeks` (at least one week
  stays), `weeklyPayment = ceil(remaining / weeksLeft)`. Extending is not offered.

### 4. The `Loan` aggregate and its sagas

`PENDING_DISBURSEMENT → ACTIVE → CLOSED`, or `ACTIVE → DEFAULTED → CLOSED` (a defaulted loan can
still be repaid by the player). A loan has **at most one money request in flight** (`pending_*`
columns): the installment job skips it, a repayment or a shortening is refused with
`banking.payment_pending`. Request ids are UUID v5 (namespace fixed in `LoanRequestIds`) of:

| request | name | wallet command, reason |
|---|---|---|
| disbursement | `loan:<loanId>:disburse` | `CreditRequested`, `loan.disbursement` |
| installment attempt `n` | `loan:<loanId>:installment:<n>` | `DebitRequested`, `loan.installment` |
| repayment `n` | `loan:<loanId>:repay:<n>` | `DebitRequested`, `loan.repayment` |
| refund of a late debit | `loan:<loanId>:refund:<requestId>` | `CreditRequested`, `loan.refund` |

- **Take (ours).** Under the player's advisory xact lock: quote at today's rate, check the standing
  (bank unlocked, not defaulted, limit), insert the loan and its disbursement credit. `202`.
- **Disbursement.** `WalletCredited` → `ACTIVE`, first installment due one game week after the game
  instant of the answer, `LoanDisbursed`. A credit is never refused; an unanswered one is re-sent
  with the **same** request id (the wallet de-duplicates) at most 5 times by the payment timeout job.
- **Installments (ours).** Every attempt is a new installment row numbered `n = 1, 2, …` (a retry
  after a miss is `n + 1`), so each attempt has its own request id. `WalletDebited` → `PAID`,
  `remaining −= amount`, `weeksLeft − 1`, misses reset, next due one game week after the previous
  **scheduled** due instant (a late payment does not shift the schedule), `LoanInstallmentPaid`;
  `remaining = 0` → `CLOSED`, `LoanRepaid`. `WalletDebitRejected` → `MISSED`, penalty,
  `LoanInstallmentMissed`, retry next game day or `DEFAULTED` + `LoanDefaulted`. A defaulted loan
  gets no more automatic installments.
- **Payment timeout (ours, like the operations study timeout).** A request unanswered for
  `app.banking.payment-timeout` (2 min real time): a disbursement is re-sent; an installment attempt
  is `TIMED_OUT` (no penalty, retried next game day); a repayment is `CANCELLED`
  (`banking.payment_timeout`). A debit that still arrives later is refunded once with a
  `loan.refund` credit (the wallet counts it under `refunds` by its `.refund` suffix).
- **Answers** are applied idempotently: inbox by `eventId`, a repeat or a wrong-kind answer changes
  nothing; a request id that is not ours is ignored.

### 5. Locks (ADR 0019)

Lock order: the player's advisory xact lock `banking.player:<playerId>`, then the loan row
`PESSIMISTIC_WRITE`. Taking a loan, a repayment, a shortening and a wallet answer take both (an
answer can default a loan, which a new loan's check must see). The jobs take only loan rows, with
`FOR UPDATE SKIP LOCKED`, and never wait for a player lock while holding one, so there is no cycle.
Child rows are written only under the loan row. Backstops: unique request ids, PKs
`(loan_id, installment_no)` and `(loan_id, repayment_no)`, `unlocked_bank` PK with
`ON CONFLICT DO NOTHING`.

### 6. Jobs

| job | lease | interval | work |
|---|---|---|---|
| `InstallmentJob` | `banking.installments` | 30 s | claims due loans (`ACTIVE`, nothing pending, `next_attempt_at <= gameNow`) ≤ 25 per claim, keyset by id, then one mini transaction per loan with a domain re-check |
| `PaymentTimeoutJob` | `banking.payment-timeout` | 15 s | claims loans whose request is older than the timeout, ≤ 25 per batch, domain re-check |

Both: `JobLeases` with `JobSchedules.leaseDuration`, released in `finally`, jittered initial delay,
at most 40 batches per run, no remote call, off with `app.banking.scheduling.enabled=false`.

### 7. Published language

Topic `banking.loan.events.v1`, key `playerId`: `LoanDisbursed`, `LoanInstallmentPaid`,
`LoanInstallmentMissed`, `LoanRepaid`, `LoanDefaulted` (v1, payloads in ARCHITECTURE.md section 7).
`installment` in the two installment events is the attempt number `n`. Consumed:
`research.ResearchCompleted` v1 (tolerant: unknown kinds, absent or null `effects`, `ref` and
`value` are ignored; a `BANK_UNLOCK` without `ref` falls back to the bank whose unlock research is
`researchId`), `world.GameWorldStarted` v1, the wallet's answers.

### 8. HTTP API (frozen; player from the JWT `sub` only)

`GET /api/banking/banks`, `GET /api/banking/quote` (no side effects), `POST /api/banking/loans`
(`202`), `GET /api/banking/loans` (newest first, without installments), `GET /api/banking/loans/{id}`
(with installments and repayments), `POST …/{id}/repayments {amount}` and `…/repay-all` (`202
{loanId, requestId}`), `POST …/{id}/shorten {weeks}` (`200` loan). Error codes as in the brief, plus
two additive ones **(ours)**: `banking.bank_not_found` (404, an unknown or malformed `bankId`) and
`banking.loan_not_active` (409, repaying or shortening a loan that is not `ACTIVE` / `DEFAULTED`).
A foreign or malformed loan id is `banking.loan_not_found` (404). A busy database is `503
system.busy` with `Retry-After`.

## Deferred

- Financial-markets loans: a rating from structural-profit forecasts needs the progression context.
- The loan's effect on the structural profit: events carry `weeklyPayment`, so the progression round
  can subtract one seventh of it per day.
- Market loans between players.
- Extending a term (the source describes shortening only).

## Consequences

- Positive: rates need no storage and no job; every replica computes the same quote. Every money
  movement is a wallet command with a deterministic request id, so redelivery never pays twice.
- Negative: a player can hold several loans at one bank; the limit is on the sum. Penalties can
  outlive the term: when the weeks run out with something left, the remainder stays due weekly
  until paid or defaulted.
- The wallet's cash-flow categories gain `loans` (ADR 0028 amendment to ADR 0025).
