package com.airlinemanager.joblease;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JobSchedulesTest {

    @Test
    void leaseIsTwiceTheIntervalCappedAtFiveMinutes() {
        assertThat(JobSchedules.leaseDuration(Duration.ofSeconds(30))).isEqualTo(Duration.ofMinutes(1));
        assertThat(JobSchedules.leaseDuration(Duration.ofMinutes(1))).isEqualTo(Duration.ofMinutes(2));
        assertThat(JobSchedules.leaseDuration(Duration.ofMinutes(10))).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void initialDelayIsBetweenOneAndTwoIntervals() {
        SplittableRandom random = new SplittableRandom(42);
        Duration interval = Duration.ofSeconds(30);
        for (int i = 0; i < 1000; i++) {
            Duration delay = JobSchedules.jitteredInitialDelay(interval, random);
            assertThat(delay).isBetween(interval, interval.multipliedBy(2));
        }
    }

    @Test
    void rejectsNonPositiveIntervals() {
        assertThatThrownBy(() -> JobSchedules.leaseDuration(Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JobSchedules.jitteredInitialDelay(Duration.ofSeconds(-1), new SplittableRandom()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
