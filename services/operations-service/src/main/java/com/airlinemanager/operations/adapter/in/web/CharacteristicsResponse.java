package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.application.port.in.CharacteristicsView;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.DayEffects;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@code GET /api/operations/characteristics} and {@code PUT /api/operations/spending} (round 9 brief, B5).
 * Percentages have up to 2 decimals and are negative for a malus; {@code extrasPerPassenger} is CASH per carried
 * passenger and leg. Round 11 (brief S-d, additive): {@code services}, the points from today's service settings
 * per characteristic (all six, signed integers). Round 12 (brief T-f, additive): {@code training}, today's staff
 * training points {@code T[c]} per characteristic (all six, integers {@code >= 0}).
 */
record CharacteristicsResponse(LocalDate gameDay, int spendingLevel, Instant spendingChangeableAt,
                               Map<String, Integer> values, Map<String, Integer> researchPoints, Bonuses bonuses,
                               Map<String, Integer> services, Map<String, Integer> training) {

    record Bonuses(BigDecimal economyShortHaulPercent, BigDecimal premiumPercent, BigDecimal economyBusinessPercent,
                   BigDecimal longHaulPercent, BigDecimal extrasPerPassenger, BigDecimal costPercent) {
    }

    static CharacteristicsResponse from(CharacteristicsView v) {
        Map<String, Integer> values = new LinkedHashMap<>();
        for (Characteristic c : Characteristic.values()) {
            values.put(c.name(), v.values().of(c));
        }
        Map<String, Integer> points = new LinkedHashMap<>();
        for (Characteristic c : Characteristic.ALLOCATABLE) {
            points.put(c.name(), v.researchPoints().getOrDefault(c, 0));
        }
        Map<String, Integer> services = new LinkedHashMap<>();
        for (Characteristic c : Characteristic.values()) {
            services.put(c.name(), v.servicePoints().getOrDefault(c, 0));
        }
        Map<String, Integer> training = new LinkedHashMap<>();
        for (Characteristic c : Characteristic.values()) {
            training.put(c.name(), v.trainingPoints().getOrDefault(c, 0));
        }
        DayEffects e = v.effects();
        return new CharacteristicsResponse(v.gameDay(), v.spendingLevel().value(), v.spendingChangeableAt(), values,
                points, new Bonuses(DayEffects.percent(e.economyShortHaulBp()), DayEffects.percent(e.premiumBp()),
                DayEffects.percent(e.economyBusinessBp()), DayEffects.percent(e.longHaulBp()),
                e.extrasPerPassenger(), e.spending().costPercent()), services, training);
    }
}
