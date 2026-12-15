package com.airlinemanager.cargo.config;

import com.airlinemanager.cargo.adapter.in.scheduling.CargoSettlementJob;
import com.airlinemanager.joblease.JobSchedules;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Runs {@link CargoSettlementJob} with a fixed delay and a random initial delay between one and two intervals, so
 * replicas started together drift apart (ADR 0019). The job takes its lease itself. Off with
 * {@code app.cargo.scheduling.enabled=false}.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.cargo.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig implements SchedulingConfigurer {

    private final CargoSettlementJob settlementJob;

    SchedulingConfig(CargoSettlementJob settlementJob) {
        this.settlementJob = settlementJob;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addFixedDelayTask(new FixedDelayTask(settlementJob, settlementJob.interval(),
                JobSchedules.jitteredInitialDelay(settlementJob.interval(), ThreadLocalRandom.current())));
    }
}
