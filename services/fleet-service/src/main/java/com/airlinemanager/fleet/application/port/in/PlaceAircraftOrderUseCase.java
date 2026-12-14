package com.airlinemanager.fleet.application.port.in;

/**
 * Places a multiple-aircraft order: the order row and one {@code wallet.DebitRequested} for the total, in
 * one transaction (ADR 0039).
 */
public interface PlaceAircraftOrderUseCase {

    /**
     * @throws com.airlinemanager.fleet.domain.exception.InvalidQuantityException outside 1..10
     * @throws com.airlinemanager.fleet.domain.exception.ModelNotFoundException   unknown model
     * @throws com.airlinemanager.fleet.domain.exception.InvalidCabinException    the cabin does not fit
     * @throws com.airlinemanager.fleet.domain.exception.ModelLockedException     gated and not unlocked
     */
    AircraftOrderView place(PlaceAircraftOrderCommand command);
}
