package com.airlinemanager.outbox;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.random.RandomGenerator;

/** In-memory fakes for the relay unit tests. No Spring context, no Docker. */
final class RelayFakes {

    private RelayFakes() {
    }

    /** A mutable row of the fake {@code outbox_event} table. */
    static final class Row {
        final UUID id = UUID.randomUUID();
        final String aggregateType = "Thing";
        final String aggregateId;
        final Instant occurredAt;
        String payload = "{\"name\":\"n\"}";
        OutboxStatus status = OutboxStatus.PENDING;
        Instant nextAttemptAt;
        Instant lockedUntil;
        UUID lockToken;
        Instant deadAt;
        Instant publishedAt;
        int attempts;
        String lastError;

        Row(String aggregateId, Instant occurredAt) {
            this.aggregateId = aggregateId;
            this.occurredAt = occurredAt;
            this.nextAttemptAt = occurredAt;
        }
    }

    /**
     * Implements the {@link JpaOutboxStore} semantics in memory (same predicates, same fencing).
     * Records whether a store call is in progress, so a send inside one can be detected.
     */
    static class FakeStore implements OutboxStore {
        final Map<UUID, Row> rows = Collections.synchronizedMap(new LinkedHashMap<>());
        /** Per thread: a send on the same thread during a store call would be a network call inside a transaction. */
        final ThreadLocal<Boolean> inCall = ThreadLocal.withInitial(() -> false);
        final List<String> callbackThreads = new CopyOnWriteArrayList<>();
        final AtomicInteger claims = new AtomicInteger();
        final Deque<Integer> deleteResults = new ArrayDeque<>();
        final List<DeadEvent> reapResult = new ArrayList<>();

        Row add(String aggregateId, Instant occurredAt) {
            Row row = new Row(aggregateId, occurredAt);
            rows.put(row.id, row);
            return row;
        }

        Row only() {
            return rows.values().iterator().next();
        }

        private <T> T call(java.util.function.Supplier<T> body) {
            inCall.set(true);
            try {
                synchronized (rows) {
                    return body.get();
                }
            } finally {
                inCall.set(false);
            }
        }

        @Override
        public List<DeadEvent> reapExhausted(Instant now, int maxAttempts) {
            return call(() -> {
                List<DeadEvent> dead = new ArrayList<>(reapResult);
                reapResult.clear();
                return dead;
            });
        }

        @Override
        public List<ClaimedEvent> claim(Instant now, Instant lockedUntil, UUID token, int maxAttempts, int limit) {
            claims.incrementAndGet();
            return call(() -> rows.values().stream()
                    .filter(r -> r.status == OutboxStatus.PENDING && !r.nextAttemptAt.isAfter(now)
                            && (r.lockedUntil == null || r.lockedUntil.isBefore(now)) && r.attempts < maxAttempts)
                    .filter(r -> rows.values().stream().noneMatch(p -> p.status == OutboxStatus.PENDING
                            && p.aggregateId.equals(r.aggregateId) && p.occurredAt.isBefore(r.occurredAt)))
                    .sorted(Comparator.comparing((Row r) -> r.occurredAt))
                    .limit(limit)
                    .map(r -> {
                        r.lockedUntil = lockedUntil;
                        r.lockToken = token;
                        r.attempts++;
                        return new ClaimedEvent(r.id, r.aggregateType, r.aggregateId, "test.ThingHappened", 1,
                                "test.topic", r.payload, r.occurredAt, r.attempts);
                    })
                    .toList());
        }

        private Optional<Row> fenced(UUID id, UUID token) {
            callbackThreads.add(Thread.currentThread().getName());
            Row row = rows.get(id);
            return row != null && token.equals(row.lockToken) && row.status == OutboxStatus.PENDING
                    ? Optional.of(row) : Optional.empty();
        }

        @Override
        public boolean markPublished(UUID id, UUID token, Instant now) {
            return call(() -> fenced(id, token).map(r -> {
                r.status = OutboxStatus.PUBLISHED;
                r.publishedAt = now;
                r.lockedUntil = null;
                r.lockToken = null;
                r.lastError = null;
                return true;
            }).orElse(false));
        }

        @Override
        public boolean reschedule(UUID id, UUID token, Instant nextAttemptAt, String error) {
            return call(() -> fenced(id, token).map(r -> {
                r.nextAttemptAt = nextAttemptAt;
                r.lastError = error;
                r.lockedUntil = null;
                r.lockToken = null;
                return true;
            }).orElse(false));
        }

        @Override
        public boolean markDead(UUID id, UUID token, Instant now, String error) {
            return call(() -> fenced(id, token).map(r -> {
                r.status = OutboxStatus.DEAD;
                r.deadAt = now;
                r.lastError = error;
                r.lockedUntil = null;
                r.lockToken = null;
                return true;
            }).orElse(false));
        }

        @Override
        public int deletePublishedBefore(Instant cutoff, int limit) {
            return call(() -> deleteResults.isEmpty() ? 0 : deleteResults.pop());
        }

        @Override
        public Optional<Instant> oldestPendingOccurredAt() {
            return call(() -> rows.values().stream().filter(r -> r.status == OutboxStatus.PENDING)
                    .map(r -> r.occurredAt).min(Comparator.naturalOrder()));
        }
    }

    /**
     * A {@link KafkaTemplate} that never touches a broker. Every send is checked: no transaction may
     * be active and no store call may be in progress (rule R2).
     */
    static final class FakeKafka extends KafkaTemplate<String, String> {
        final List<ProducerRecord<String, String>> sent = new CopyOnWriteArrayList<>();
        final List<String> violations = new CopyOnWriteArrayList<>();
        final FakeStore store;
        volatile Function<ProducerRecord<String, String>, CompletableFuture<SendResult<String, String>>> behaviour =
                record -> CompletableFuture.completedFuture(null);

        FakeKafka(FakeStore store) {
            super(new DefaultKafkaProducerFactory<>(Map.of()));
            this.store = store;
        }

        @Override
        public CompletableFuture<SendResult<String, String>> send(ProducerRecord<String, String> record) {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                violations.add("send inside a transaction");
            }
            if (store.inCall.get()) {
                violations.add("send inside a store call");
            }
            sent.add(record);
            return behaviour.apply(record);
        }
    }

    static final class CountingMetrics implements OutboxMetrics {
        final AtomicInteger claimed = new AtomicInteger();
        final AtomicInteger published = new AtomicInteger();
        final AtomicInteger failed = new AtomicInteger();
        final AtomicInteger dead = new AtomicInteger();

        @Override public void claimed(int count) { claimed.addAndGet(count); }
        @Override public void published() { published.incrementAndGet(); }
        @Override public void failed() { failed.incrementAndGet(); }
        @Override public void dead() { dead.incrementAndGet(); }
    }

    /** Always the smallest (or the largest) value of a bounded draw: deterministic jitter. */
    static final class FixedRandom implements RandomGenerator {
        private final boolean max;

        FixedRandom(boolean max) {
            this.max = max;
        }

        @Override public long nextLong() { return 0; }
        @Override public long nextLong(long bound) { return max ? bound - 1 : 0; }
        @Override public double nextDouble() { return max ? Math.nextDown(1.0) : 0.0; }
    }

    /** Returns the given instants in turn, then keeps returning the last one. */
    static final class StepClock extends Clock {
        private final Deque<Instant> instants;
        private Instant last;

        StepClock(Instant... instants) {
            this.instants = new ArrayDeque<>(List.of(instants));
            this.last = instants[0];
        }

        @Override public synchronized Instant instant() {
            if (!instants.isEmpty()) {
                last = instants.pop();
            }
            return last;
        }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
    }
}
