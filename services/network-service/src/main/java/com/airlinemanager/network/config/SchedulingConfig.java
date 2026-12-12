package com.airlinemanager.network.config;

import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.network.adapter.in.scheduling.PaymentTimeoutJob;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Runs the payment timeout job ({@link PaymentTimeoutJob}) with a fixed delay and a random initial
 * delay between one and two intervals, so replicas started together drift apart (ADR 0019). The job
 * takes its lease itself. Off with {@code app.network.scheduling.enabled=false}.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.network.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig implements SchedulingConfigurer {

    private final PaymentTimeoutJob paymentTimeoutJob;

    SchedulingConfig(PaymentTimeoutJob paymentTimeoutJob) {
        this.paymentTimeoutJob = paymentTimeoutJob;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addFixedDelayTask(new FixedDelayTask(paymentTimeoutJob, paymentTimeoutJob.interval(),
                JobSchedules.jitteredInitialDelay(paymentTimeoutJob.interval(), ThreadLocalRandom.current())));
    }
}
