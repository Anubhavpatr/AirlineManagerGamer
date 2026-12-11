package com.airlinemanager.network.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Runs the payment timeout job ({@code PaymentTimeoutJob}). Off with {@code app.network.scheduling.enabled=false}. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.network.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig {
}
