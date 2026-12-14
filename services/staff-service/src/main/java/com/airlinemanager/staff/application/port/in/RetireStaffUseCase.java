package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.PlayerId;

/**
 * Retires idle permanent staff, free and at once.
 *
 * @throws com.airlinemanager.staff.domain.exception.InvalidWorkersException       {@code staff.invalid_workers}
 * @throws com.airlinemanager.staff.domain.exception.NotEnoughIdleWorkersException {@code staff.not_enough_idle_workers}
 */
public interface RetireStaffUseCase {

    WorkforceView retire(PlayerId playerId, Integer workers);
}
