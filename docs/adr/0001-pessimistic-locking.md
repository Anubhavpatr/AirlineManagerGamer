# ADR 0001: Pessimistic locking instead of optimistic locking

- Status: accepted; amended by [ADR 0018](0018-outbox-relay-mini-transactions.md) and [ADR 0019](0019-database-coordination-and-job-leases.md)
- Date: 2026-12-11
- Supersedes: ARCHITECTURE.md section 5, "Use optimistic locking (`version` column) on every aggregate table"

## Context

The guide asked for a `version` column with optimistic locking on every aggregate table. With
optimistic locking, concurrent writers do not wait: the loser fails at commit with an
`OptimisticLockException` and the caller must retry. The project owner wants concurrent writes to
wait instead of failing.

## Decision

Concurrency control is **pessimistic**. Aggregate tables have **no `version` column** and JPA
entities have **no `@Version`**.

1. **Changing an existing aggregate:** the persistence adapter loads it with
   `LockModeType.PESSIMISTIC_WRITE` (Spring Data: `@Lock(PESSIMISTIC_WRITE)` on a
   `findByIdForUpdate` query; SQL: `SELECT … FOR UPDATE`). The row stays locked until the use
   case's transaction ends, so a second writer waits instead of failing.
2. **Creating something that must be unique** (there is no row to lock yet, e.g. registering a
   username): take a transaction-scoped PostgreSQL advisory lock on the unique value
   (`AdvisoryLocks.lockForTransaction`, in `libs/outbox`) **before** the uniqueness check. Take
   several locks in a fixed order (e.g. username, then email) so two transactions cannot deadlock.
   The unique constraint stays as a safety net and is translated into the domain exception.
3. Lock only inside the use case's single `@Transactional` method (one aggregate per
   transaction), and keep those transactions short: no remote calls while holding a lock.
   ~~The outbox relay's Kafka send is the one deliberate exception (it is bounded by
   `send-timeout`).~~ *Withdrawn (amendment, 2026-12-12): there is no exception. No network call
   runs inside a database transaction (ADR 0019 rule R2); the relay claims rows in one mini
   transaction and sends after the commit (ADR 0018).*
4. Queries and read-only use cases do not lock.

## Consequences

- Writers to the same aggregate queue instead of failing; no retry logic in application services.
- Throughput on a hot aggregate (e.g. a `Wallet` under many concurrent debits) is limited by lock
  hold time. If that becomes a problem, revisit with a new ADR.
- Deadlocks are possible if a transaction locks several rows in varying order. The
  one-aggregate-per-transaction rule plus fixed lock order prevents them; PostgreSQL detects any
  that slip through and aborts one transaction.
- Lost updates by a client acting on stale data it read in an *earlier* request are not detected
  (there is no version to compare). Use cases that need that check must express it as a domain
  rule (e.g. "balance must still be at least X").

## Amendment (2026-12-12)

Amended by [ADR 0018](0018-outbox-relay-mini-transactions.md) and
[ADR 0019](0019-database-coordination-and-job-leases.md): the relay's Kafka send is no longer an
exception (rule R2, no network call inside a transaction); scheduled jobs claim rows with
`FOR UPDATE SKIP LOCKED` under a job lease; every connection has `lock_timeout = 5s`, so "writers
wait" now means "wait up to 5 s, then 503 or a Kafka retry". ADR 0019 holds the full lock
inventory.
