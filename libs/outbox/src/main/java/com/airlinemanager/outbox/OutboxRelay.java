package com.airlinemanager.outbox;

import com.airlinemanager.outbox.OutboxStore.ClaimedEvent;
import com.airlinemanager.outbox.OutboxStore.DeadEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.random.RandomGenerator;

/**
 * Polling publisher of the transactional outbox (ARCHITECTURE.md section 7, ADR 0018). Safe with
 * any number of replicas: coordination is in the database only (lease + fencing token + {@code
 * FOR UPDATE SKIP LOCKED}), and no transaction is ever open while Kafka is called.
 *
 * <p>One tick ({@link #relayOnce()}):
 * <ol>
 *   <li><b>reap</b> (mini transaction): leased rows that used every attempt and whose lease
 *       expired (their replica died mid-send) become {@code DEAD};</li>
 *   <li><b>claim</b> (mini transaction, one statement): due rows, the oldest {@code PENDING} row of
 *       each aggregate only, leased until {@code now + lease-duration} under a fresh token,
 *       {@code attempts + 1}. Commit: no transaction or lock stays open;</li>
 *   <li><b>send</b> (no transaction): {@code kafkaTemplate.send(record)} without waiting,
 *       {@code orTimeout(send-timeout)}, and the result handled by a callback on the bounded
 *       callback executor, so the Kafka producer I/O thread never runs database code;</li>
 *   <li><b>callback</b> (mini transaction, fenced by {@code lock_token}): {@code PUBLISHED}, or a
 *       retry at {@code now + backoff}, or {@code DEAD} on the last attempt. An update that matches
 *       no row means the lease expired and another replica owns the row: WARN, nothing else.</li>
 * </ol>
 * Delivery is at-least-once: a timed-out send may still reach the broker, and a lost lease can
 * publish an event twice. Consumers de-duplicate by {@code eventId} ({@link ProcessedEventStore}).
 * Per-aggregate order holds because a row is only claimed once every earlier row of its aggregate
 * is no longer {@code PENDING}.
 */
public class OutboxRelay implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    static final int MAX_ERROR_LENGTH = 2000;
    static final String LEASE_DEADLINE_ERROR = "lease deadline reached before send";

    private final OutboxStore store;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final OutboxProperties.Relay config;
    private final String producer;
    private final Clock clock;
    private final RandomGenerator random;
    private final Executor callbackExecutor;
    private final ExecutorService ownedCallbackExecutor;
    private final OutboxMetrics metrics;
    private final OutboxBackoff backoff;
    private final AtomicInteger inFlight = new AtomicInteger();
    private volatile Runnable onPublished = () -> { };

    /** Production constructor: owns a fixed pool of {@code callback-threads} callback threads. */
    OutboxRelay(OutboxStore store, KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper,
                OutboxProperties properties, String producer, Clock clock, RandomGenerator random,
                OutboxMetrics metrics) {
        this(store, kafkaTemplate, objectMapper, properties, producer, clock, random,
                newCallbackExecutor(properties.getRelay().getCallbackThreads()), true, metrics);
    }

    /** Test constructor: callbacks run on the given executor, which the caller owns. */
    OutboxRelay(OutboxStore store, KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper,
                OutboxProperties properties, String producer, Clock clock, RandomGenerator random,
                Executor callbackExecutor, OutboxMetrics metrics) {
        this(store, kafkaTemplate, objectMapper, properties, producer, clock, random, callbackExecutor, false, metrics);
    }

    private OutboxRelay(OutboxStore store, KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper,
                        OutboxProperties properties, String producer, Clock clock, RandomGenerator random,
                        Executor callbackExecutor, boolean ownsExecutor, OutboxMetrics metrics) {
        properties.validate();
        this.store = store;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.config = properties.getRelay();
        this.producer = producer;
        this.clock = clock;
        this.random = random;
        this.callbackExecutor = callbackExecutor;
        this.ownedCallbackExecutor = ownsExecutor ? (ExecutorService) callbackExecutor : null;
        this.metrics = metrics;
        this.backoff = OutboxBackoff.of(config);
        metrics.oldestPendingAge(this::oldestPendingAgeSeconds);
    }

    /**
     * Runs one tick: reap, claim, send. Returns how many rows were claimed (and handed to Kafka);
     * their results arrive later on the callback executor. Must be called with no transaction open.
     */
    public int relayOnce() {
        requireNoTransaction();
        Instant now = clock.instant();
        int maxAttempts = config.getMaxAttempts();

        for (DeadEvent dead : store.reapExhausted(now, maxAttempts)) {
            metrics.dead();
            log.warn("Outbox event {} ({}) is DEAD after {} attempts: {}",
                    dead.id(), dead.eventType(), dead.attempts(), dead.lastError());
        }

        int capacity = config.getBatchSize() - inFlight.get(); // bound sends in flight to batch-size
        if (capacity <= 0) {
            return 0;
        }
        UUID token = UUID.randomUUID();
        Instant lockedUntil = now.plus(config.getLeaseDuration());
        List<ClaimedEvent> claimed = store.claim(now, lockedUntil, token, maxAttempts, capacity);
        if (claimed.isEmpty()) {
            return 0;
        }
        metrics.claimed(claimed.size());

        // Never start a send that could still be running when the lease (and the row) passes to
        // another replica: send() may block (metadata wait) before it returns its future.
        Instant lastSendStart = lockedUntil.minus(config.getSendTimeout());
        for (ClaimedEvent row : claimed) {
            inFlight.incrementAndGet();
            if (clock.instant().isAfter(lastSendStart)) {
                handleResult(row, token, CompletableFuture.failedFuture(new TimeoutException(LEASE_DEADLINE_ERROR)));
            } else {
                handleResult(row, token, send(row));
            }
        }
        return claimed.size();
    }

    /** Deletes one batch (at most {@code batch-size}) of {@code PUBLISHED} rows older than {@code retention}. */
    public int cleanupBatch() {
        requireNoTransaction();
        Instant cutoff = clock.instant().minus(config.getRetention());
        return store.deletePublishedBefore(cutoff, config.getBatchSize());
    }

    /** Deletes old {@code PUBLISHED} rows batch by batch until a batch is not full. {@code DEAD} rows stay. */
    public int cleanup() {
        int total = 0;
        int deleted;
        do {
            deleted = cleanupBatch();
            total += deleted;
        } while (deleted >= config.getBatchSize());
        return total;
    }

    /** Waits until no send is in flight (all callbacks done) or the timeout passes. */
    public boolean awaitIdle(Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (inFlight.get() > 0) {
            if (System.nanoTime() - deadline >= 0) {
                return false;
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    int inFlight() {
        return inFlight.get();
    }

    /** Called (on a callback thread) each time a row was marked published; the scheduler wakes up. */
    void onPublished(Runnable listener) {
        this.onPublished = listener;
    }

    @Override
    public void close() {
        if (ownedCallbackExecutor != null) {
            ownedCallbackExecutor.shutdown();
            try {
                ownedCallbackExecutor.awaitTermination(config.getSendTimeout().toMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private CompletableFuture<?> send(ClaimedEvent row) {
        try {
            return kafkaTemplate.send(toRecord(row));
        } catch (Exception e) { // unbuildable record, serializer error, producer closed, max.block.ms
            return CompletableFuture.failedFuture(e);
        }
    }

    private void handleResult(ClaimedEvent row, UUID token, CompletableFuture<?> sent) {
        sent.orTimeout(config.getSendTimeout().toMillis(), TimeUnit.MILLISECONDS)
                .whenCompleteAsync((result, error) -> onSendComplete(row, token, error), callbackExecutor)
                .exceptionally(error -> {
                    // Only reached here (not from the callback, which catches everything) when the
                    // executor refused the task, i.e. during shutdown. The lease expires normally.
                    if (unwrap(error) instanceof RejectedExecutionException) {
                        inFlight.decrementAndGet();
                        log.warn("Outbox callback for event {} rejected (shutting down); the row is retried after its lease",
                                row.id());
                    }
                    return null;
                });
    }

    /** Runs on the callback executor. Each store call is its own mini transaction. */
    private void onSendComplete(ClaimedEvent row, UUID token, Throwable sendError) {
        try {
            Instant now = clock.instant();
            if (sendError == null) {
                if (store.markPublished(row.id(), token, now)) {
                    metrics.published();
                    onPublished.run();
                } else {
                    lostLease(row, "published");
                }
                return;
            }
            Throwable cause = unwrap(sendError);
            String error = cause instanceof TimeoutException && cause.getMessage() == null // from orTimeout
                    ? "TimeoutException: no broker acknowledgement within " + config.getSendTimeout().toMillis() + " ms"
                    : describe(sendError);
            metrics.failed();
            if (row.attempts() >= config.getMaxAttempts()) {
                if (store.markDead(row.id(), token, now, error)) {
                    metrics.dead();
                    log.warn("Outbox event {} ({}) is DEAD after {} attempts: {}",
                            row.id(), row.eventType(), row.attempts(), error);
                } else {
                    lostLease(row, "failed for the last time");
                }
            } else {
                Duration wait = backoff.delay(row.attempts(), random);
                if (store.reschedule(row.id(), token, now.plus(wait), error)) {
                    log.warn("Outbox relay could not publish event {} ({}) to {} (attempt {}/{}): {}. Retry in {} ms.",
                            row.id(), row.eventType(), row.topic(), row.attempts(), config.getMaxAttempts(),
                            error, wait.toMillis());
                } else {
                    lostLease(row, "failed");
                }
            }
        } catch (RuntimeException e) {
            // Database unavailable etc.: the row keeps its lease, then is claimed again (attempt counted).
            log.warn("Outbox callback for event {} could not record the send result: {}", row.id(), e.toString());
        } finally {
            inFlight.decrementAndGet();
        }
    }

    private void lostLease(ClaimedEvent row, String outcome) {
        log.warn("Outbox event {} ({}) {} but its lease was lost (another replica re-claimed it); "
                        + "nothing changed. Kafka may see it twice, consumers de-duplicate by eventId.",
                row.id(), row.eventType(), outcome);
    }

    private ProducerRecord<String, String> toRecord(ClaimedEvent row) throws Exception {
        EventEnvelope envelope = new EventEnvelope(
                row.id(), row.eventType(), row.eventVersion(), row.aggregateType(),
                row.aggregateId(), row.occurredAt(), producer, objectMapper.readTree(row.payload()));
        ProducerRecord<String, String> record = new ProducerRecord<>(
                row.topic(), row.aggregateId(), objectMapper.writeValueAsString(envelope));
        record.headers()
                .add(new RecordHeader(EventHeaders.EVENT_ID, bytes(row.id().toString())))
                .add(new RecordHeader(EventHeaders.EVENT_TYPE, bytes(row.eventType())))
                .add(new RecordHeader(EventHeaders.EVENT_VERSION, bytes(Integer.toString(row.eventVersion()))));
        return record;
    }

    private double oldestPendingAgeSeconds() {
        try {
            return store.oldestPendingOccurredAt()
                    .map(oldest -> Math.max(0, Duration.between(oldest, clock.instant()).toMillis()) / 1000.0)
                    .orElse(0.0);
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }

    /** Rule R2: the relay talks to Kafka, so it must never run inside a database transaction. */
    static void requireNoTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Remote call inside a database transaction: "
                    + "the outbox relay sends to Kafka and must run with no transaction open");
        }
    }

    static ExecutorService newCallbackExecutor(int threads) {
        AtomicInteger number = new AtomicInteger();
        return Executors.newFixedThreadPool(threads, runnable -> {
            Thread thread = new Thread(runnable, "outbox-callback-" + number.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    private static Throwable unwrap(Throwable error) {
        Throwable e = error;
        while ((e instanceof CompletionException || e instanceof ExecutionException) && e.getCause() != null) {
            e = e.getCause();
        }
        return e;
    }

    static String describe(Throwable error) {
        Throwable e = unwrap(error);
        StringBuilder message = new StringBuilder(text(e));
        Throwable cause = e.getCause();
        if (cause != null && cause != e) {
            message.append(" (cause: ").append(text(cause)).append(')');
        }
        return message.length() > MAX_ERROR_LENGTH ? message.substring(0, MAX_ERROR_LENGTH) : message.toString();
    }

    private static String text(Throwable e) {
        return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }
}
