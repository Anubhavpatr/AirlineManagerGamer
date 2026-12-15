package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.out.CharacteristicAllocations;
import com.airlinemanager.operations.application.port.out.DemandPenaltyHistory;
import com.airlinemanager.operations.application.port.out.FlownAircraftReplica;
import com.airlinemanager.operations.application.port.out.RouteMarketRepository;
import com.airlinemanager.operations.application.port.out.ServiceSettingsRepository;
import com.airlinemanager.operations.application.port.out.SpendingLevels;
import com.airlinemanager.operations.application.port.out.TrainingPointsHistory;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.CharacteristicValues;
import com.airlinemanager.operations.domain.model.CharacteristicsRule;
import com.airlinemanager.operations.domain.model.DayEffects;
import com.airlinemanager.operations.domain.model.DaySettlement;
import com.airlinemanager.operations.domain.model.FlownSegment;
import com.airlinemanager.operations.domain.model.GameCalendar;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.RouteMarket;
import com.airlinemanager.operations.domain.model.ServiceSettings;
import com.airlinemanager.operations.domain.model.SpendingLevel;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads what one player's game day needs for the characteristics (round 9 brief, B3 and B4): the segments that
 * overlap the day, their route markets, the spending level in force that day, the allocated research points and
 * (round 11, brief S-b) the service settings in force that day and (round 12, brief T-f) the staff training points
 * in force that day, and (round 13, brief U-d) the cargo demand penalty in force that day, and derives the values and their effects. Plain reads in the caller's transaction (no locks); used by the
 * settlement, the characteristics query and the market view, so the player is shown what is paid.
 */
public class DayCharacteristics {

    private final FlownAircraftReplica replica;
    private final RouteMarketRepository markets;
    private final SpendingLevels spending;
    private final CharacteristicAllocations allocations;
    private final ServiceSettingsRepository services;
    private final TrainingPointsHistory training;
    private final DemandPenaltyHistory penalties;
    private final DaySettlement daySettlement;
    private final CharacteristicsRule rule;

    public DayCharacteristics(FlownAircraftReplica replica, RouteMarketRepository markets, SpendingLevels spending,
                              CharacteristicAllocations allocations, ServiceSettingsRepository services,
                              TrainingPointsHistory training, DemandPenaltyHistory penalties,
                              DaySettlement daySettlement, CharacteristicsRule rule) {
        this.replica = replica;
        this.markets = markets;
        this.spending = spending;
        this.allocations = allocations;
        this.services = services;
        this.training = training;
        this.penalties = penalties;
        this.daySettlement = daySettlement;
        this.rule = rule;
    }

    /**
     * One player's game day: its inputs, values and effects. {@code training}: {@code T[c]} in force that day (all
     * six characteristics, round 12).
     */
    public record Day(LocalDate day, List<FlownSegment> segments, Map<RouteId, RouteMarket> markets,
                      SpendingLevel level, Map<Characteristic, Integer> allocated, ServiceSettings services,
                      CharacteristicValues values, DayEffects effects, Map<Characteristic, Integer> training) {
    }

    public Day of(PlayerId playerId, LocalDate day) {
        List<FlownSegment> segments = replica.findByPlayerOverlapping(playerId, GameCalendar.startOf(day),
                GameCalendar.startOf(day.plusDays(1)));
        Set<RouteId> routes = new LinkedHashSet<>();
        segments.forEach(s -> routes.add(s.routeId()));
        Map<RouteId, RouteMarket> byRoute = routes.isEmpty() ? Map.of() : markets.findByIds(routes);
        SpendingLevel level = spending.levelOn(playerId, day);
        Map<Characteristic, Integer> allocated = allocations.totals(playerId);
        ServiceSettings settings = services.settingsOn(playerId, day);
        Map<Characteristic, Integer> trained = training.pointsOn(playerId, day);
        CharacteristicValues values = rule.compute(daySettlement.flightsOn(day, segments, byRoute), level, allocated,
                settings.points(), trained);
        return new Day(day, segments, byRoute, level, allocated, settings, values,
                rule.effects(values, level, settings.costPerPassenger())
                        .withDemandPenalty(penalties.penaltyBpOn(playerId, day)), trained);
    }

    /** {@code T[c]} in force on {@code day}, all six characteristics (plain read; round 12). */
    public Map<Characteristic, Integer> trainingOn(PlayerId playerId, LocalDate day) {
        return training.pointsOn(playerId, day);
    }

    /** The service settings in force on {@code day} (plain read). */
    public ServiceSettings servicesOn(PlayerId playerId, LocalDate day) {
        return services.settingsOn(playerId, day);
    }

    public CharacteristicsRule rule() {
        return rule;
    }
}
