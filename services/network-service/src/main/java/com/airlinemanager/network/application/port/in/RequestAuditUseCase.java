package com.airlinemanager.network.application.port.in;

/**
 * Requests a paid audit of a possible route and asks the wallet for the fee (ADR 0015). The audit
 * is {@code PENDING_PAYMENT} until the wallet answers; its result is computed then.
 *
 * @throws com.airlinemanager.network.domain.exception.SameAirportException          {@code network.same_airport}
 * @throws com.airlinemanager.network.domain.exception.HubRequiredException          {@code network.hub_required}
 * @throws com.airlinemanager.network.domain.exception.TooCloseException             {@code network.too_close}
 * @throws com.airlinemanager.network.domain.exception.AirportNotFoundException      {@code network.airport_not_found}
 * @throws com.airlinemanager.network.domain.exception.AirportsUnavailableException {@code network.airports_unavailable}
 */
public interface RequestAuditUseCase {

    AuditView request(RequestAuditCommand command);
}
