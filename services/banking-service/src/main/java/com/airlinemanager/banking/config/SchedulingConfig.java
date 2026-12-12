package com.airlinemanager.banking.config;

import com.airlinemanager.banking.adapter.in.scheduling.InstallmentJob;
import com.airlinemanager.banking.adapter.in.scheduling.PaymentTimeoutJob;
import com.airlinemanager.joblease.JobSchedules;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Runs {@link InstallmentJob} and {@link PaymentTimeoutJob} with a fixed delay and a random initial delay
 * between one and two intervals, so replicas started together drift apart (ADR 0019). Each job takes its
 * lease itself. Off with {@code app.banking.scheduling.enabled=false}.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.banking.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig implements SchedulingConfigurer {

    private final InstallmentJob installmentJob;
    private final PaymentTimeoutJob paymentTimeoutJob;

    SchedulingConfig(InstallmentJob installmentJob, PaymentTimeoutJob paymentTimeoutJob) {
        this.installmentJob = installmentJob;
        this.paymentTimeoutJob = paymentTimeoutJob;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addFixedDelayTask(new FixedDelayTask(installmentJob, installmentJob.interval(),
                JobSchedules.jitteredInitialDelay(installmentJob.interval(), ThreadLocalRandom.current())));
        registrar.addFixedDelayTask(new FixedDelayTask(paymentTimeoutJob, paymentTimeoutJob.interval(),
                JobSchedules.jitteredInitialDelay(paymentTimeoutJob.interval(), ThreadLocalRandom.current())));
    }
}
