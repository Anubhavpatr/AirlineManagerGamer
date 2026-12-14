package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.CharacteristicValues;
import com.airlinemanager.operations.domain.model.DayEffects;
import com.airlinemanager.operations.domain.model.SpendingLevel;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

/**
 * The player's characteristics today (round 9 brief, B5).
 *
 * @param gameDay              the current game day, {@code null} before the game clock started
 * @param spendingLevel        the newest level chosen (it may apply from the next game day)
 * @param spendingChangeableAt game instant from which the level can change again, {@code null} when it can now
 * @param values               today's values (today's level in force, today's flights)
 * @param researchPoints       the allocated research points of the five allocatable characteristics
 * @param effects              today's bonuses and cost multiplier
 * @param servicePoints        {@code S[c]} of today's service settings, every characteristic (round 11)
 * @param trainingPoints       {@code T[c]}, today's staff training points, every characteristic (round 12)
 */
public record CharacteristicsView(LocalDate gameDay, SpendingLevel spendingLevel, Instant spendingChangeableAt,
                                  CharacteristicValues values, Map<Characteristic, Integer> researchPoints,
                                  DayEffects effects, Map<Characteristic, Integer> servicePoints,
                                  Map<Characteristic, Integer> trainingPoints) {

    /** Without training (every training point 0; round 11 shape). */
    public CharacteristicsView(LocalDate gameDay, SpendingLevel spendingLevel, Instant spendingChangeableAt,
                               CharacteristicValues values, Map<Characteristic, Integer> researchPoints,
                               DayEffects effects, Map<Characteristic, Integer> servicePoints) {
        this(gameDay, spendingLevel, spendingChangeableAt, values, researchPoints, effects, servicePoints, Map.of());
    }

    /** Without services (every service point 0). */
    public CharacteristicsView(LocalDate gameDay, SpendingLevel spendingLevel, Instant spendingChangeableAt,
                               CharacteristicValues values, Map<Characteristic, Integer> researchPoints,
                               DayEffects effects) {
        this(gameDay, spendingLevel, spendingChangeableAt, values, researchPoints, effects, Map.of(), Map.of());
    }
}
