package com.airlinemanager.progression.config;

import com.airlinemanager.joblease.JobSchedules;
import com.airlinemanager.progression.adapter.in.scheduling.RankPublishJob;
import com.airlinemanager.progression.adapter.in.scheduling.RankingJob;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Runs {@link RankingJob} and {@link RankPublishJob} with a fixed delay and a random initial delay between one
 * and two intervals, so replicas started together drift apart (ADR 0019). Each job takes its lease itself. Off
 * with {@code app.progression.scheduling.enabled=false}.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.progression.scheduling", name = "enabled", havingValue = "true",
        matchIfMissing = true)
class SchedulingConfig implements SchedulingConfigurer {

    private final RankingJob rankingJob;
    private final RankPublishJob rankPublishJob;

    SchedulingConfig(RankingJob rankingJob, RankPublishJob rankPublishJob) {
        this.rankingJob = rankingJob;
        this.rankPublishJob = rankPublishJob;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addFixedDelayTask(new FixedDelayTask(rankingJob, rankingJob.interval(),
                JobSchedules.jitteredInitialDelay(rankingJob.interval(), ThreadLocalRandom.current())));
        registrar.addFixedDelayTask(new FixedDelayTask(rankPublishJob, rankPublishJob.interval(),
                JobSchedules.jitteredInitialDelay(rankPublishJob.interval(), ThreadLocalRandom.current())));
    }
}
