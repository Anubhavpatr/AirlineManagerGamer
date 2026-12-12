package com.airlinemanager.fleet.application.service;

import com.airlinemanager.fleet.application.port.in.GetSaleQuoteQuery;
import com.airlinemanager.fleet.application.port.in.SaleQuoteView;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.GameClockRepository;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/** A quote, read without locks: the sale itself checks the value again under the row lock (ADR 0020). */
public class GetSaleQuoteService implements GetSaleQuoteQuery {

    private final AircraftRepository aircraft;
    private final GameClockRepository clocks;
    private final Clock clock;

    public GetSaleQuoteService(AircraftRepository aircraft, GameClockRepository clocks, Clock clock) {
        this.aircraft = aircraft;
        this.clocks = clocks;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public SaleQuoteView quote(PlayerId playerId, AircraftId aircraftId) {
        Aircraft plane = aircraft.findById(aircraftId)
                .filter(a -> a.isOwnedBy(playerId))
                .orElseThrow(() -> new AircraftNotFoundException("No aircraft " + aircraftId));
        return SaleQuoteView.of(aircraftId, plane.saleValue(clocks.current(), clock.instant()));
    }
}
