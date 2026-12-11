package com.airlinemanager.fleet.application.port.in;

/**
 * Orders an aircraft and asks the wallet for its price. The aircraft is {@code PENDING_PAYMENT}
 * until the wallet answers (or the payment times out).
 *
 * @throws com.airlinemanager.fleet.domain.exception.ModelNotFoundException {@code fleet.model_not_found}
 * @throws com.airlinemanager.fleet.domain.exception.InvalidCabinException  {@code fleet.invalid_cabin}
 */
public interface OrderAircraftUseCase {

    AircraftView order(OrderAircraftCommand command);
}
