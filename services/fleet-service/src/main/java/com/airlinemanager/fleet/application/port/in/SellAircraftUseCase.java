package com.airlinemanager.fleet.application.port.in;

/**
 * Sells one of the player's aircraft to the market (ADR 0020): one transaction on one aggregate, under
 * its row lock. The credit goes to the wallet through the outbox.
 */
public interface SellAircraftUseCase {

    /**
     * @throws com.airlinemanager.fleet.domain.exception.AircraftNotFoundException     unknown, or not the player's
     * @throws com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException not in service
     * @throws com.airlinemanager.fleet.domain.exception.AircraftAssignedException     assigned to a route
     * @throws com.airlinemanager.fleet.domain.exception.PaymentPendingException       a money request is pending
     * @throws com.airlinemanager.fleet.domain.exception.SaleValueChangedException     worth less than {@code minValue}
     */
    SaleView sell(SellAircraftCommand command);
}
