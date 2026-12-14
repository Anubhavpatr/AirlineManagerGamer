package com.airlinemanager.staff.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.staff.domain.model.JobRules;
import com.airlinemanager.staff.domain.model.Wages;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JobRulesTest {

    @Test
    void aHubBrings25Jobs() {
        assertThat(JobRules.hubJobs()).isEqualTo(25);
    }

    @ParameterizedTest(name = "{0} km -> {1} jobs")
    @CsvSource({"0, 6", "1, 6", "1499, 6", "1500, 7", "1501, 7", "2999, 7", "3000, 8", "15000, 16"})
    void routeJobsGrowEvery1500Km(long km, int jobs) {
        assertThat(JobRules.routeJobs(km)).isEqualTo(jobs);
    }

    @ParameterizedTest(name = "{0}/{1}/{2} seats -> {3} jobs")
    @CsvSource({
            "0, 0, 0, 3",
            "1, 0, 0, 4",
            "30, 0, 0, 4",   // 30 cabin units: one job
            "31, 0, 0, 5",   // 31: two
            "60, 0, 0, 5",
            "0, 15, 0, 4",   // 30 units of business
            "0, 0, 11, 5",   // 33 units of first
            "150, 20, 10, 11" // 150 + 40 + 30 = 220 units: 3 + ceil(7.33) = 11
    })
    void aircraftJobsFollowTheCabinUnits(int economy, int business, int first, int jobs) {
        assertThat(JobRules.aircraftJobs(economy, business, first)).isEqualTo(jobs);
    }

    @Test
    void cabinUnitsWeighBusinessTwiceAndFirstThreeTimes() {
        assertThat(JobRules.cabinUnits(10, 10, 10)).isEqualTo(60);
    }

    @Test
    void negativeInputsAreRefused() {
        assertThatThrownBy(() -> JobRules.routeJobs(-1)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> JobRules.aircraftJobs(-1, 0, 0)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void wagesAndPayroll() {
        Wages w = Wages.defaults();
        assertThat(w).isEqualTo(new Wages(120, 60, 300));
        assertThat(w.dailyPayroll(27, 10)).isEqualTo(27 * 120 + 10 * 60);
        assertThat(w.dailyPayroll(0, 0)).isZero();
        assertThat(w.hiringCost(10)).isEqualTo(3_000);
        assertThat(w.samePayAs(new Wages(120, 60, 999))).isTrue();
        assertThat(w.samePayAs(new Wages(121, 60, 300))).isFalse();
        assertThatThrownBy(() -> new Wages(0, 60, 300)).isInstanceOf(InvariantViolationException.class);
    }
}
