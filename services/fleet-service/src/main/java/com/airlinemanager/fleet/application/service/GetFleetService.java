package com.airlinemanager.fleet.application.service;

import com.airlinemanager.fleet.application.port.in.AircraftView;
import com.airlinemanager.fleet.application.port.in.GetFleetQuery;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.GameClockRepository;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.GameClock;
import com.airlinemanager.fleet.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

public class GetFleetService implements GetFleetQuery {

    private final AircraftRepository aircraft;
    private final GameClockRepository clocks;
    private final Clock clock;

    public GetFleetService(AircraftRepository aircraft, GameClockRepository clocks, Clock clock) {
        this.aircraft = aircraft;
        this.clocks = clocks;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AircraftView> listAircraft(PlayerId playerId) {
        GameClock gameClock = clocks.current();
        Instant now = clock.instant();
        return aircraft.findByPlayer(playerId).stream()
                .filter(a -> a.status() != AircraftStatus.SOLD) // kept for history, not listed (ADR 0020)
                .map(a -> AircraftView.of(a, gameClock, now)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AircraftView getAircraft(PlayerId playerId, AircraftId aircraftId) {
        return aircraft.findById(aircraftId)
                .filter(a -> a.isOwnedBy(playerId))
                .map(a -> AircraftView.of(a, clocks.current(), clock.instant()))
                .orElseThrow(() -> new AircraftNotFoundException("No aircraft " + aircraftId));
    }
}
