package com.airlinemanager.staff.config;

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
 */
@ConfigurationProperties(prefix = "app.staff")
public record StaffProperties(WagesProperties wages, Duration payrollInterval, Duration paymentTimeout,
                              Duration paymentTimeoutInterval) {

    /** {@code app.staff.wages.*}; a missing value takes the default. */
    public record WagesProperties(Long agencyPerDay, Long permanentPerDay, Long hiringCost) {
    }

    Wages domainWages() {
        Wages defaults = Wages.defaults();
        if (wages == null) {
            return defaults;
        }
        return new Wages(
                wages.agencyPerDay() == null ? defaults.agencyPerDay() : wages.agencyPerDay(),
                wages.permanentPerDay() == null ? defaults.permanentPerDay() : wages.permanentPerDay(),
                wages.hiringCost() == null ? defaults.hiringCost() : wages.hiringCost());
    }

    Duration timeout() {
        return paymentTimeout == null ? Duration.ofMinutes(2) : paymentTimeout;
    }
}
