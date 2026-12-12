package com.airlinemanager.research.config;

import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.research.adapter.in.scheduling.BudgetJob;
import com.airlinemanager.research.adapter.in.scheduling.CompletionJob;
import com.airlinemanager.research.adapter.in.scheduling.PaymentTimeoutJob;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Runs the three jobs with a fixed delay and a random initial delay between one and two intervals, so
 * replicas started together drift apart (ADR 0019). Each job takes its lease itself. Off with
 * {@code app.research.scheduling.enabled=false}.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.research.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig implements SchedulingConfigurer {

    private final BudgetJob budgetJob;
    private final CompletionJob completionJob;
    private final PaymentTimeoutJob paymentTimeoutJob;

    SchedulingConfig(BudgetJob budgetJob, CompletionJob completionJob, PaymentTimeoutJob paymentTimeoutJob) {
        this.budgetJob = budgetJob;
        this.completionJob = completionJob;
        this.paymentTimeoutJob = paymentTimeoutJob;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        for (var job : List.of(new Scheduled(budgetJob, budgetJob.interval()),
                new Scheduled(completionJob, completionJob.interval()),
                new Scheduled(paymentTimeoutJob, paymentTimeoutJob.interval()))) {
            registrar.addFixedDelayTask(new FixedDelayTask(job.task(), job.interval(),
                    JobSchedules.jitteredInitialDelay(job.interval(), ThreadLocalRandom.current())));
        }
    }

    private record Scheduled(Runnable task, java.time.Duration interval) {
    }
}
