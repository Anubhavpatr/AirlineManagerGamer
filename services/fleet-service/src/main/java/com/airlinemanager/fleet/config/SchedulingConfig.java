package com.airlinemanager.fleet.config;

import com.airlinemanager.fleet.adapter.in.scheduling.PaymentTimeoutJob;
import com.airlinemanager.fleet.adapter.in.scheduling.WornOutAircraftJob;
import com.airlinemanager.joblease.JobSchedules;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Runs the payment timeout and worn-out jobs with a fixed delay and a random initial delay between
 * one and two intervals, so replicas started together drift apart (ADR 0019). Each job takes its
 * lease itself. Off with {@code app.fleet.scheduling.enabled=false}.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.fleet.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig implements SchedulingConfigurer {

    private final PaymentTimeoutJob paymentTimeoutJob;
    private final WornOutAircraftJob wornOutAircraftJob;

    SchedulingConfig(PaymentTimeoutJob paymentTimeoutJob, WornOutAircraftJob wornOutAircraftJob) {
        this.paymentTimeoutJob = paymentTimeoutJob;
        this.wornOutAircraftJob = wornOutAircraftJob;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addFixedDelayTask(jittered(paymentTimeoutJob, paymentTimeoutJob.interval()));
        registrar.addFixedDelayTask(jittered(wornOutAircraftJob, wornOutAircraftJob.interval()));
    }

    private static FixedDelayTask jittered(Runnable job, Duration interval) {
        return new FixedDelayTask(job, interval, JobSchedules.jitteredInitialDelay(interval, ThreadLocalRandom.current()));
    }
}
