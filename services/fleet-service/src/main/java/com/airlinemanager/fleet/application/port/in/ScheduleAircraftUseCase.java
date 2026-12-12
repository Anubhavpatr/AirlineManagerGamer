package com.airlinemanager.fleet.application.port.in;

/**
 * Assigns an aircraft to one of the player's active routes with a weekly calendar of departures,
 * replacing its whole week in one transaction (ADR 0021). Same checks as
 * {@link AssignAircraftUseCase}, plus:
 *
 * @throws com.airlinemanager.fleet.domain.exception.InvalidScheduleException {@code fleet.invalid_schedule}
 * @throws com.airlinemanager.fleet.domain.exception.ScheduleOverlapException {@code fleet.schedule_overlap}
 */
public interface ScheduleAircraftUseCase {

    AircraftView schedule(ScheduleAircraftCommand command);
}
