package com.airlinemanager.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.random.RandomGenerator;

/**
 * Drives {@link OutboxRelay} on one dedicated thread ({@code outbox-relay}), so ticks never overlap
 * within an instance. Self-contained: services do not need {@code @EnableScheduling}.
 *
 * <p>No coordination between replicas happens here (ADR 0018): every replica runs this loop, and the
 * database (lease, fencing token, {@code SKIP LOCKED}) keeps them apart. Each loop:
 * <ol>
 *   <li>one relay tick;</li>
 *   <li>when due (every {@code cleanup-interval}), one cleanup batch; while batches come back full,
 *       one more batch after every tick, so a large backlog never delays relaying for long;</li>
 *   <li>sleep {@code poll-interval × random(1.0 … 1.5)} (replicas drift apart), or less if a callback
 *       published a row: the wake flag starts the next tick at once, so the next event of the same
 *       aggregate is not delayed by the poll interval. A local latency optimisation only.</li>
 * </ol>
 * The {@code synchronized} lifecycle methods manage this local thread; they are not business
 * coordination (the one exception to rule R1, see ADR 0019).
 */
public class OutboxRelayScheduler implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayScheduler.class);

    private final OutboxRelay relay;
    private final OutboxProperties properties;
    private final RandomGenerator random;
    /** The wake flag: one slot; {@code offer} sets it, the loop's {@code poll(timeout)} waits for it. */
    private final BlockingQueue<Boolean> wake = new ArrayBlockingQueue<>(1);

    private ExecutorService executor;
    private volatile boolean running;

    public OutboxRelayScheduler(OutboxRelay relay, OutboxProperties properties, RandomGenerator random) {
        this.relay = relay;
        this.properties = properties;
        this.random = random;
    }

    @Override
    public synchronized void start() {
        if (executor != null) {
            return;
        }
        running = true;
        relay.onPublished(this::wake);
        executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "outbox-relay");
            t.setDaemon(true);
            return t;
        });
        executor.execute(this::loop);
        log.info("Outbox relay started (poll every {} ms + jitter, batch {}, lease {} ms, max attempts {})",
                properties.getRelay().getPollInterval().toMillis(), properties.getRelay().getBatchSize(),
                properties.getRelay().getLeaseDuration().toMillis(), properties.getRelay().getMaxAttempts());
    }

    /** Asks the loop to run the next tick now. Safe from any thread; never blocks. */
    void wake() {
        wake.offer(Boolean.TRUE);
    }

    private void loop() {
        long cleanupEveryNanos = properties.getRelay().getCleanupInterval().toNanos();
        long nextCleanup = System.nanoTime() + cleanupEveryNanos;
        boolean cleanupBacklog = false;
        while (running) {
            tick();
            if (cleanupBacklog || System.nanoTime() - nextCleanup >= 0) {
                if (!cleanupBacklog) {
                    nextCleanup = System.nanoTime() + cleanupEveryNanos;
                }
                cleanupBacklog = cleanupBatch();
            }
            if (!running) {
                return;
            }
            try {
                wake.poll(sleepMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void tick() {
        try {
            relay.relayOnce();
        } catch (Exception e) {
            // Database unavailable etc. Never let the exception kill the loop.
            log.warn("Outbox relay tick failed: {}", e.toString());
        }
    }

    /** Returns true if the batch was full, i.e. more old rows are probably waiting. */
    private boolean cleanupBatch() {
        try {
            int deleted = relay.cleanupBatch();
            if (deleted > 0) {
                log.debug("Outbox cleanup deleted {} published rows", deleted);
            }
            return deleted >= properties.getRelay().getBatchSize();
        } catch (Exception e) {
            log.warn("Outbox cleanup failed: {}", e.toString());
            return false;
        }
    }

    /** {@code poll-interval × random(1.0 … 1.5)}. */
    long sleepMillis() {
        long base = properties.getRelay().getPollInterval().toMillis();
        return (long) (base * (1.0 + random.nextDouble() * 0.5));
    }

    @Override
    public synchronized void stop() {
        if (executor == null) {
            return;
        }
        running = false;
        wake();
        executor.shutdown();
        Duration grace = properties.getRelay().getSendTimeout().plusSeconds(1);
        try {
            if (!executor.awaitTermination(grace.toMillis(), TimeUnit.MILLISECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        // Let the callbacks of sends already handed to Kafka record their result.
        if (!relay.awaitIdle(grace)) {
            log.warn("Outbox relay stopped with {} sends still in flight; their leases expire and they are retried",
                    relay.inFlight());
        }
        executor = null;
    }

    @Override
    public synchronized boolean isRunning() {
        return executor != null;
    }

    /** Stop the relay before the DataSource and Kafka producer are shut down. */
    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 1000;
    }
}
