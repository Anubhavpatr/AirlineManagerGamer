package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.CharacteristicsView;
import com.airlinemanager.operations.application.port.in.GetCharacteristicsQuery;
import com.airlinemanager.operations.application.port.out.CharacteristicAllocations;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.SpendingLevels;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.CharacteristicValues;
import com.airlinemanager.operations.domain.model.GameCalendar;
import com.airlinemanager.operations.domain.model.GameClock;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.ServiceSettings;
import com.airlinemanager.operations.domain.model.SpendingChange;
import com.airlinemanager.operations.domain.model.SpendingLevel;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The player's characteristics on the current game day (round 9 brief, B5). Reads only. */
public class GetCharacteristicsService implements GetCharacteristicsQuery {

    private final DayCharacteristics dayCharacteristics;
    private final SpendingLevels spending;
    private final CharacteristicAllocations allocations;
    private final GameClockRepository clocks;
    private final Duration cooldown;
    private final Clock clock;

    public GetCharacteristicsService(DayCharacteristics dayCharacteristics, SpendingLevels spending,
                                     CharacteristicAllocations allocations, GameClockRepository clocks,
                                     Duration cooldown, Clock clock) {
        this.dayCharacteristics = dayCharacteristics;
        this.spending = spending;
        this.allocations = allocations;
        this.clocks = clocks;
        this.cooldown = cooldown;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public CharacteristicsView characteristics(PlayerId playerId) {
        GameClock gameClock = clocks.current();
        Instant gameNow = gameClock.gameTimeAt(clock.instant());
        Optional<SpendingChange> newest = spending.findNewest(playerId);
        SpendingLevel chosen = newest.map(SpendingChange::level).orElse(SpendingLevel.NEUTRAL);
        Instant changeableAt = SpendingChange.changeableAt(newest, cooldown, gameNow).orElse(null);
        if (!gameClock.isStarted()) {
            Map<Characteristic, Integer> allocated = allocations.totals(playerId);
            ServiceSettings services = dayCharacteristics.servicesOn(playerId, GameCalendar.dayOf(gameNow));
            Map<Characteristic, Integer> training = dayCharacteristics.trainingOn(playerId, GameCalendar.dayOf(gameNow));
            CharacteristicValues values = dayCharacteristics.rule().compute(List.of(), SpendingLevel.NEUTRAL, allocated,
                    services.points(), training);
            return new CharacteristicsView(null, chosen, changeableAt, values, researchPoints(allocated),
                    dayCharacteristics.rule().effects(values, SpendingLevel.NEUTRAL, services.costPerPassenger()),
                    services.points(), training);
        }
        DayCharacteristics.Day today = dayCharacteristics.of(playerId, GameCalendar.dayOf(gameNow));
        return new CharacteristicsView(today.day(), chosen, changeableAt, today.values(),
                researchPoints(today.allocated()), today.effects(), today.services().points(), today.training());
    }

    private static Map<Characteristic, Integer> researchPoints(Map<Characteristic, Integer> allocated) {
        Map<Characteristic, Integer> points = new EnumMap<>(Characteristic.class);
        for (Characteristic c : Characteristic.ALLOCATABLE) {
            points.put(c, Math.max(0, allocated.getOrDefault(c, 0)));
        }
        return points;
    }
}
