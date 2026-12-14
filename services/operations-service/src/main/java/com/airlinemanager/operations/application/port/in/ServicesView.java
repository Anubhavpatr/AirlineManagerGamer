package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.ServiceGroup;
import com.airlinemanager.operations.domain.model.ServiceId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * The player's services (round 11 brief S-d).
 *
 * @param gameDay          the current game day, {@code null} before the game clock started
 * @param services         all twelve, in catalogue order
 * @param points           {@code S[c]} of today's settings, every characteristic
 * @param costPerPassenger CASH per passenger of today's settings (may be negative)
 */
public record ServicesView(LocalDate gameDay, List<Line> services, Map<Characteristic, Integer> points,
                           long costPerPassenger) {

    /**
     * One service.
     *
     * @param setting        today's setting
     * @param nextSetting    the pending setting, {@code null} when none
     * @param effectiveFrom  the game day the pending setting applies from, {@code null} when none
     * @param changeableAt   game instant from which the service can change again, {@code null} when it can now
     */
    public record Line(ServiceId serviceId, ServiceGroup group, int setting, Integer nextSetting,
                       LocalDate effectiveFrom, Instant changeableAt, boolean budgetUnlocked,
                       boolean premiumUnlocked) {
    }
}
