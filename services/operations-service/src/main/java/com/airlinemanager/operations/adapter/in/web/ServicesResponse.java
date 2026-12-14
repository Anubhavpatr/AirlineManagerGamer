package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.application.port.in.ServicesView;
import com.airlinemanager.operations.domain.model.Characteristic;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code GET /api/operations/services} and the {@code 200} of {@code PUT /api/operations/services/{serviceId}}
 * (round 11 brief S-d, frozen). {@code services}: all twelve in catalogue order; {@code points} and
 * {@code costPerPassenger}: today's settings; {@code gameDay} null before the world clock starts.
 */
record ServicesResponse(LocalDate gameDay, List<Line> services, Map<String, Integer> points, long costPerPassenger) {

    record Line(String serviceId, String group, int setting, Integer nextSetting, LocalDate effectiveFrom,
                Instant changeableAt, boolean budgetUnlocked, boolean premiumUnlocked) {
    }

    static ServicesResponse from(ServicesView v) {
        Map<String, Integer> points = new LinkedHashMap<>();
        for (Characteristic c : Characteristic.values()) {
            points.put(c.name(), v.points().getOrDefault(c, 0));
        }
        return new ServicesResponse(v.gameDay(), v.services().stream().map(l -> new Line(l.serviceId().name(),
                l.group().name(), l.setting(), l.nextSetting(), l.effectiveFrom(), l.changeableAt(), l.budgetUnlocked(),
                l.premiumUnlocked())).toList(), points, v.costPerPassenger());
    }
}
