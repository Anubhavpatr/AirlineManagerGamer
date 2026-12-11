package com.airlinemanager.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "outbox")
public class OutboxProperties {

    /** Name written to the envelope's {@code producer} field. Defaults to spring.application.name. */
    private String producer;

    private final Relay relay = new Relay();

    public static class Relay {
        /** Set false to run a service without publishing (rows accumulate in outbox_event). */
        private boolean enabled = true;
        private Duration pollInterval = Duration.ofMillis(500);
        private int batchSize = 100;
        /** Max wait for a broker acknowledgement per message. */
        private Duration sendTimeout = Duration.ofSeconds(10);
        private Duration cleanupInterval = Duration.ofHours(1);
        /** How long published rows are kept before the cleanup job deletes them. */
        private Duration retention = Duration.ofDays(7);

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public Duration getPollInterval() { return pollInterval; }
        public void setPollInterval(Duration pollInterval) { this.pollInterval = pollInterval; }
        public int getBatchSize() { return batchSize; }
        public void setBatchSize(int batchSize) { this.batchSize = batchSize; }
        public Duration getSendTimeout() { return sendTimeout; }
        public void setSendTimeout(Duration sendTimeout) { this.sendTimeout = sendTimeout; }
        public Duration getCleanupInterval() { return cleanupInterval; }
        public void setCleanupInterval(Duration cleanupInterval) { this.cleanupInterval = cleanupInterval; }
        public Duration getRetention() { return retention; }
        public void setRetention(Duration retention) { this.retention = retention; }
    }

    public String getProducer() { return producer; }
    public void setProducer(String producer) { this.producer = producer; }
    public Relay getRelay() { return relay; }
}
