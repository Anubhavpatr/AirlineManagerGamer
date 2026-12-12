package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.RequestAuditUseCase;
import com.airlinemanager.operations.application.port.in.StudyView;
import com.airlinemanager.operations.application.port.out.AirportCatalogue;
import com.airlinemanager.operations.domain.exception.AirportNotFoundException;
import com.airlinemanager.operations.domain.exception.SameAirportException;
import com.airlinemanager.operations.domain.model.AirportSnapshot;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.PlayerId;

/**
 * Looks both airports up in the World context outside any transaction (ADR 0019 R2), then hands over
 * to {@link AuditRequester}. The snapshots taken here are what the result is computed from.
 */
public class RequestAuditService implements RequestAuditUseCase {

    private final AirportCatalogue airports;
    private final AuditRequester requester;

    public RequestAuditService(AirportCatalogue airports, AuditRequester requester) {
        this.airports = airports;
        this.requester = requester;
    }

    @Override
    public StudyView requestAudit(PlayerId playerId, Iata from, Iata to) {
        if (from.equals(to)) {
            throw new SameAirportException(from);
        }
        AirportSnapshot origin = airports.findByIata(from).orElseThrow(() -> new AirportNotFoundException(from));
        AirportSnapshot destination = airports.findByIata(to).orElseThrow(() -> new AirportNotFoundException(to));
        return requester.request(playerId, origin, destination);
    }
}
