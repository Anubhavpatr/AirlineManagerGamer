package com.airlinemanager.fleet.config;

import com.airlinemanager.fleet.adapter.in.scheduling.DeliveryJob;
import com.airlinemanager.fleet.adapter.in.scheduling.OrderFulfilmentJob;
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
 * Runs the payment timeout, worn-out, delivery and order fulfilment jobs with a fixed delay and a random initial delay between
 * one and two intervals, so replicas started together drift apart (ADR 0019). Each job takes its
 * lease itself. Off with {@code app.fleet.scheduling.enabled=false}.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.fleet.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig implements SchedulingConfigurer {

    private final PaymentTimeoutJob paymentTimeoutJob;
    private final WornOutAircraftJob wornOutAircraftJob;
    private final DeliveryJob deliveryJob;
    private final OrderFulfilmentJob orderFulfilmentJob;

    SchedulingConfig(PaymentTimeoutJob paymentTimeoutJob, WornOutAircraftJob wornOutAircraftJob,
                     DeliveryJob deliveryJob, OrderFulfilmentJob orderFulfilmentJob) {
        this.paymentTimeoutJob = paymentTimeoutJob;
        this.wornOutAircraftJob = wornOutAircraftJob;
        this.deliveryJob = deliveryJob;
        this.orderFulfilmentJob = orderFulfilmentJob;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addFixedDelayTask(jittered(paymentTimeoutJob, paymentTimeoutJob.interval()));
        registrar.addFixedDelayTask(jittered(wornOutAircraftJob, wornOutAircraftJob.interval()));
        registrar.addFixedDelayTask(jittered(deliveryJob, deliveryJob.interval()));
        registrar.addFixedDelayTask(jittered(orderFulfilmentJob, orderFulfilmentJob.interval()));
    }

    private static FixedDelayTask jittered(Runnable job, Duration interval) {
        return new FixedDelayTask(job, interval, JobSchedules.jitteredInitialDelay(interval, ThreadLocalRandom.current()));
    }
}
