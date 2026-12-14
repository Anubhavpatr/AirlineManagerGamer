package com.airlinemanager.staff.config;

import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.staff.adapter.in.scheduling.HiringTimeoutJob;
import com.airlinemanager.staff.adapter.in.scheduling.PayrollJob;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Runs {@link PayrollJob} and {@link HiringTimeoutJob} with a fixed delay and a random initial delay between one and
 * two intervals, so replicas started together drift apart (ADR 0019). Each job takes its lease itself. Off with
 * {@code app.staff.scheduling.enabled=false}.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.staff.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig implements SchedulingConfigurer {

    private final PayrollJob payrollJob;
    private final HiringTimeoutJob hiringTimeoutJob;

    SchedulingConfig(PayrollJob payrollJob, HiringTimeoutJob hiringTimeoutJob) {
        this.payrollJob = payrollJob;
        this.hiringTimeoutJob = hiringTimeoutJob;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addFixedDelayTask(new FixedDelayTask(payrollJob, payrollJob.interval(),
                JobSchedules.jitteredInitialDelay(payrollJob.interval(), ThreadLocalRandom.current())));
        registrar.addFixedDelayTask(new FixedDelayTask(hiringTimeoutJob, hiringTimeoutJob.interval(),
                JobSchedules.jitteredInitialDelay(hiringTimeoutJob.interval(), ThreadLocalRandom.current())));
    }
}
