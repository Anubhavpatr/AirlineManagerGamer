package com.airlinemanager.cargo.application.service;

import com.airlinemanager.cargo.application.port.in.CargoRouteView;
import com.airlinemanager.cargo.application.port.in.CargoServicesView;
import com.airlinemanager.cargo.application.port.in.CargoView;
import com.airlinemanager.cargo.application.port.in.GetCargoQuery;
import com.airlinemanager.cargo.application.port.out.CargoDayRepository;
import com.airlinemanager.cargo.application.port.out.CargoMarketRepository;
import com.airlinemanager.cargo.application.port.out.CargoServicesRepository;
import com.airlinemanager.cargo.application.port.out.CargoUnlockRepository;
import com.airlinemanager.cargo.application.port.out.FreighterSegments;
import com.airlinemanager.cargo.application.port.out.GameClockRepository;
import com.airlinemanager.cargo.domain.model.CargoCharacteristic;
import com.airlinemanager.cargo.domain.model.CargoDay;
import com.airlinemanager.cargo.domain.model.CargoServices;
import com.airlinemanager.cargo.domain.model.CargoSettings;
import com.airlinemanager.cargo.domain.model.FreighterSegment;
import com.airlinemanager.cargo.domain.model.GameCalendar;
import com.airlinemanager.cargo.domain.model.GameClock;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Reads the player's cargo. Nothing is locked; the numbers are those of the current game day. */
public class GetCargoService implements GetCargoQuery {

    private final CargoMarketRepository markets;
    private final FreighterSegments segments;
    private final CargoServicesRepository services;
    private final CargoUnlockRepository unlocks;
    private final CargoDayRepository days;
    private final GameClockRepository clocks;
    private final Clock clock;

    public GetCargoService(CargoMarketRepository markets, FreighterSegments segments,
                           CargoServicesRepository services, CargoUnlockRepository unlocks, CargoDayRepository days,
                           GameClockRepository clocks, Clock clock) {
        this.markets = markets;
        this.segments = segments;
        this.services = services;
        this.unlocks = unlocks;
        this.days = days;
        this.clocks = clocks;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public CargoView cargo(PlayerId playerId) {
        GameClock gameClock = clocks.current();
        Instant gameNow = gameClock.gameTimeAt(clock.instant());
        LocalDate today = GameCalendar.dayOf(gameNow);
        CargoSettings settings = services(playerId, today);
        Map<RouteId, List<FreighterSegment>> byRoute = segments.findOpenByPlayer(playerId).stream()
                .collect(Collectors.groupingBy(FreighterSegment::routeId));
        List<CargoRouteView> routes = markets.findOpenByPlayer(playerId).stream()
                .map(m -> CargoRouteView.of(m, byRoute.getOrDefault(m.routeId(), List.of()), today, gameNow)).toList();
        return new CargoView(unlocks.findByPlayer(playerId).cargo(), gameClock.isStarted() ? today : null,
                settings.points(CargoCharacteristic.TRANSIT), settings.points(CargoCharacteristic.COVERAGE),
                settings.passengerDemandPenaltyBp(), routes);
    }

    private CargoSettings services(PlayerId playerId, LocalDate today) {
        return services.find(playerId).map(s -> s.settingsOn(today)).orElse(CargoSettings.NEUTRAL);
    }

    @Override
    @Transactional(readOnly = true)
    public CargoServicesView services(PlayerId playerId) {
        Instant gameNow = clocks.current().gameTimeAt(clock.instant());
        return CargoServicesView.of(services.find(playerId).orElseGet(() -> CargoServices.neutral(playerId)),
                unlocks.findByPlayer(playerId), GameCalendar.dayOf(gameNow), gameNow);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CargoDay> results(PlayerId playerId, int limit) {
        return days.findLatest(playerId, limit);
    }
}
