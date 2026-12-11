package com.airlinemanager.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Runs {@link OutboxRelay} on its own single thread (fixed delay, so passes never overlap within
 * one instance). Self-contained: services do not need {@code @EnableScheduling}.
 */
public class OutboxRelayScheduler implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayScheduler.class);

    private final OutboxRelay relay;
    private final OutboxProperties properties;
    private ScheduledExecutorService executor;

    public OutboxRelayScheduler(OutboxRelay relay, OutboxProperties properties) {
        this.relay = relay;
        this.properties = properties;
    }

    @Override
    public synchronized void start() {
        if (executor != null) {
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "outbox-relay");
            t.setDaemon(true);
            return t;
        });
        long poll = properties.getRelay().getPollInterval().toMillis();
        long cleanup = properties.getRelay().getCleanupInterval().toMillis();
        executor.scheduleWithFixedDelay(this::relay, poll, poll, TimeUnit.MILLISECONDS);
        executor.scheduleWithFixedDelay(this::cleanup, cleanup, cleanup, TimeUnit.MILLISECONDS);
        log.info("Outbox relay started (poll every {} ms)", poll);
    }

    private void relay() {
        try {
            int n;
            do {
                n = relay.relayOnce();
            } while (n >= properties.getRelay().getBatchSize()); // drain a backlog without waiting
        } catch (Exception e) {
            // Database unavailable etc. Never let the exception kill the scheduled task.
            log.warn("Outbox relay pass failed: {}", e.toString());
        }
    }

    private void cleanup() {
        try {
            int deleted = relay.cleanup();
            if (deleted > 0) {
                log.debug("Outbox cleanup deleted {} published rows", deleted);
            }
        } catch (Exception e) {
            log.warn("Outbox cleanup failed: {}", e.toString());
        }
    }

    @Override
    public synchronized void stop() {
        if (executor != null) {
            executor.shutdown();
            try {
                executor.awaitTermination(properties.getRelay().getSendTimeout().toMillis() + 1000, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            executor = null;
        }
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
