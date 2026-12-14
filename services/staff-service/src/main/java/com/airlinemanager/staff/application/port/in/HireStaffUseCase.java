package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.PlayerId;

/**
 * Converts agency workers into permanent staff (the debit goes to the wallet; the answer completes it).
 *
 * @throws com.airlinemanager.staff.domain.exception.InvalidWorkersException         {@code staff.invalid_workers}
 * @throws com.airlinemanager.staff.domain.exception.HiringPendingException          {@code staff.hiring_pending}
 * @throws com.airlinemanager.staff.domain.exception.NotEnoughAgencyWorkersException {@code staff.not_enough_agency_workers}
 */
public interface HireStaffUseCase {

    HiringRequest hire(PlayerId playerId, Integer workers);
}
