package com.airlinemanager.fleet.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Runs the payment timeout and worn-out jobs. Off with {@code app.fleet.scheduling.enabled=false}. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.fleet.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig {
}
