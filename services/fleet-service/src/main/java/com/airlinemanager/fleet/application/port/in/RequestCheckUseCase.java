package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.CheckType;
import com.airlinemanager.fleet.domain.model.PlayerId;

/**
 * Asks the wallet to pay a Check A or D of the player's aircraft; done once paid.
 *
 * @throws com.airlinemanager.fleet.domain.exception.AircraftNotFoundException     {@code fleet.aircraft_not_found}
 * @throws com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException {@code fleet.aircraft_not_in_service}
 * @throws com.airlinemanager.fleet.domain.exception.PaymentPendingException       {@code fleet.payment_pending}
 * @throws com.airlinemanager.fleet.domain.exception.CheckNotNeededException       {@code fleet.check_not_needed}
 */
public interface RequestCheckUseCase {

    CheckRequestedView requestCheck(PlayerId playerId, AircraftId aircraftId, CheckType check);
}
