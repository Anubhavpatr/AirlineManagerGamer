package com.airlinemanager.staff.config;

import com.airlinemanager.staff.domain.model.TrainingCosts;
import com.airlinemanager.staff.domain.model.Wages;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * {@code app.staff.*} (ADR 0035).
 *
 * @param wages                  wages per worker and game day and the hiring cost (defaults: the brief's numbers)
 * @param payrollInterval        how often the payroll job looks for complete game days
 * @param paymentTimeout         real time a hiring debit may stay unanswered (banking's 2 minutes)
 * @param paymentTimeoutInterval how often the hiring timeout job looks
 * @param trainingCost           round 12 (T-c): the cost per worker of each training step
 */
@ConfigurationProperties(prefix = "app.staff")
public record StaffProperties(WagesProperties wages, Duration payrollInterval, Duration paymentTimeout,
                              Duration paymentTimeoutInterval, TrainingCostProperties trainingCost) {

    /**
     * {@code app.staff.wages.*}; a missing value takes the default. {@code permanentPerDay} is the recruit wage; round
     * 12 adds {@code entryPerDay}, {@code professionalPerDay}, {@code managerPerDay}.
     */
    public record WagesProperties(Long agencyPerDay, Long permanentPerDay, Long hiringCost, Long entryPerDay,
                                  Long professionalPerDay, Long managerPerDay) {
    }

    /** {@code app.staff.training-cost.*} (round 12); a missing value takes the default. */
    public record TrainingCostProperties(Long entry, Long professional, Long manager) {
    }

    TrainingCosts domainTrainingCosts() {
        TrainingCosts defaults = TrainingCosts.defaults();
        if (trainingCost == null) {
            return defaults;
        }
        return new TrainingCosts(
                trainingCost.entry() == null ? defaults.entry() : trainingCost.entry(),
                trainingCost.professional() == null ? defaults.professional() : trainingCost.professional(),
                trainingCost.manager() == null ? defaults.manager() : trainingCost.manager());
    }

    Wages domainWages() {
        Wages defaults = Wages.defaults();
        if (wages == null) {
            return defaults;
        }
        return new Wages(
                wages.agencyPerDay() == null ? defaults.agencyPerDay() : wages.agencyPerDay(),
                wages.permanentPerDay() == null ? defaults.permanentPerDay() : wages.permanentPerDay(),
                wages.hiringCost() == null ? defaults.hiringCost() : wages.hiringCost(),
                wages.entryPerDay() == null ? defaults.entryPerDay() : wages.entryPerDay(),
                wages.professionalPerDay() == null ? defaults.professionalPerDay() : wages.professionalPerDay(),
                wages.managerPerDay() == null ? defaults.managerPerDay() : wages.managerPerDay());
    }

    Duration timeout() {
        return paymentTimeout == null ? Duration.ofMinutes(2) : paymentTimeout;
    }
}
