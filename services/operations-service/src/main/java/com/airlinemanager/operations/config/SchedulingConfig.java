package com.airlinemanager.operations.config;

import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.operations.adapter.in.scheduling.SettlementJob;
import com.airlinemanager.operations.adapter.in.scheduling.StudyTimeoutJob;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Runs {@link SettlementJob} and {@link StudyTimeoutJob} with a fixed delay and a random initial delay
 * between one and two intervals, so replicas started together drift apart (ADR 0019). Each job takes
 * its lease itself. Off with {@code app.operations.scheduling.enabled=false}.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.operations.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig implements SchedulingConfigurer {

    private final SettlementJob settlementJob;
    private final StudyTimeoutJob studyTimeoutJob;

    SchedulingConfig(SettlementJob settlementJob, StudyTimeoutJob studyTimeoutJob) {
        this.settlementJob = settlementJob;
        this.studyTimeoutJob = studyTimeoutJob;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addFixedDelayTask(new FixedDelayTask(settlementJob, settlementJob.interval(),
                JobSchedules.jitteredInitialDelay(settlementJob.interval(), ThreadLocalRandom.current())));
        registrar.addFixedDelayTask(new FixedDelayTask(studyTimeoutJob, studyTimeoutJob.interval(),
                JobSchedules.jitteredInitialDelay(studyTimeoutJob.interval(), ThreadLocalRandom.current())));
    }
}
