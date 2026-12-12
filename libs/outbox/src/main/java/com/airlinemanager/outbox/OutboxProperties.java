package com.airlinemanager.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * {@code outbox.*} configuration. Every relay key has a default here (ADR 0018), so no service
 * needs to set anything. {@link #validate()} runs when the relay is created and fails startup on
 * an inconsistent configuration.
 */
@ConfigurationProperties(prefix = "outbox")
public class OutboxProperties {

    /** Name written to the envelope's {@code producer} field. Defaults to spring.application.name. */
    private String producer;

    private final Relay relay = new Relay();

    public static class Relay {
        /** Set false to run a service without publishing (rows accumulate in outbox_event). */
        private boolean enabled = true;
        /** Base wait between ticks; each tick sleeps poll-interval × random(1.0 … 1.5). */
        private Duration pollInterval = Duration.ofMillis(500);
        /** Rows claimed per tick; also the bound on sends in flight per replica. */
        private int batchSize = 100;
        /** Max wait for a broker acknowledgement per message (orTimeout on the send future). */
        private Duration sendTimeout = Duration.ofSeconds(10);
        /** How long a claimed row stays leased to this replica. Must be larger than send-timeout. */
        private Duration leaseDuration = Duration.ofSeconds(30);
        /** The claim that makes attempts reach this value is the last; then the row is DEAD. */
        private int maxAttempts = 10;
        /** Backoff after the first failed attempt (before jitter). */
        private Duration backoffInitial = Duration.ofSeconds(2);
        /** Backoff growth per failed attempt. */
        private double backoffMultiplier = 2.0;
        /** Upper bound of the backoff (before jitter). */
        private Duration backoffMax = Duration.ofMinutes(5);
        /** Threads that run send callbacks (database updates), never the Kafka producer I/O thread. */
        private int callbackThreads = 4;
        private Duration cleanupInterval = Duration.ofHours(1);
        /** How long PUBLISHED rows are kept before the cleanup job deletes them. DEAD rows are kept. */
        private Duration retention = Duration.ofDays(7);

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public Duration getPollInterval() { return pollInterval; }
        public void setPollInterval(Duration pollInterval) { this.pollInterval = pollInterval; }
        public int getBatchSize() { return batchSize; }
        public void setBatchSize(int batchSize) { this.batchSize = batchSize; }
        public Duration getSendTimeout() { return sendTimeout; }
        public void setSendTimeout(Duration sendTimeout) { this.sendTimeout = sendTimeout; }
        public Duration getLeaseDuration() { return leaseDuration; }
        public void setLeaseDuration(Duration leaseDuration) { this.leaseDuration = leaseDuration; }
        public int getMaxAttempts() { return maxAttempts; }
        public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
        public Duration getBackoffInitial() { return backoffInitial; }
        public void setBackoffInitial(Duration backoffInitial) { this.backoffInitial = backoffInitial; }
        public double getBackoffMultiplier() { return backoffMultiplier; }
        public void setBackoffMultiplier(double backoffMultiplier) { this.backoffMultiplier = backoffMultiplier; }
        public Duration getBackoffMax() { return backoffMax; }
        public void setBackoffMax(Duration backoffMax) { this.backoffMax = backoffMax; }
        public int getCallbackThreads() { return callbackThreads; }
        public void setCallbackThreads(int callbackThreads) { this.callbackThreads = callbackThreads; }
        public Duration getCleanupInterval() { return cleanupInterval; }
        public void setCleanupInterval(Duration cleanupInterval) { this.cleanupInterval = cleanupInterval; }
        public Duration getRetention() { return retention; }
        public void setRetention(Duration retention) { this.retention = retention; }
    }

    public String getProducer() { return producer; }
    public void setProducer(String producer) { this.producer = producer; }
    public Relay getRelay() { return relay; }

    /** Throws {@link IllegalStateException} listing every invalid {@code outbox.relay.*} value. */
    public void validate() {
        StringBuilder errors = new StringBuilder();
        Relay r = relay;
        requirePositive(errors, "poll-interval", r.pollInterval);
        requirePositive(errors, "send-timeout", r.sendTimeout);
        requirePositive(errors, "lease-duration", r.leaseDuration);
        requirePositive(errors, "backoff-initial", r.backoffInitial);
        requirePositive(errors, "backoff-max", r.backoffMax);
        requirePositive(errors, "cleanup-interval", r.cleanupInterval);
        requirePositive(errors, "retention", r.retention);
        if (r.sendTimeout != null && r.leaseDuration != null && r.leaseDuration.compareTo(r.sendTimeout) <= 0) {
            errors.append("; lease-duration (").append(r.leaseDuration)
                    .append(") must be larger than send-timeout (").append(r.sendTimeout).append(')');
        }
        if (r.maxAttempts < 1) {
            errors.append("; max-attempts must be at least 1");
        }
        if (r.batchSize < 1) {
            errors.append("; batch-size must be at least 1");
        }
        if (r.callbackThreads < 1) {
            errors.append("; callback-threads must be at least 1");
        }
        if (!(r.backoffMultiplier >= 1.0) || Double.isInfinite(r.backoffMultiplier)) {
            errors.append("; backoff-multiplier must be a finite number of at least 1.0");
        }
        if (r.backoffInitial != null && r.backoffMax != null && r.backoffMax.compareTo(r.backoffInitial) < 0) {
            errors.append("; backoff-max must not be smaller than backoff-initial");
        }
        if (!errors.isEmpty()) {
            throw new IllegalStateException("Invalid outbox.relay configuration: " + errors.substring(2));
        }
    }

    private static void requirePositive(StringBuilder errors, String name, Duration value) {
        if (value == null || value.isNegative() || value.isZero()) {
            errors.append("; ").append(name).append(" must be positive");
        }
    }
}
