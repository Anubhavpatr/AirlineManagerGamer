package com.airlinemanager.fleet.application.port.in;

/**
 * Assigns (or reassigns) an aircraft to one of the player's active routes.
 *
 * @throws com.airlinemanager.fleet.domain.exception.AircraftNotFoundException     {@code fleet.aircraft_not_found}
 * @throws com.airlinemanager.fleet.domain.exception.RouteNotActiveException       {@code fleet.route_not_active}
 * @throws com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException {@code fleet.aircraft_not_in_service}
 * @throws com.airlinemanager.fleet.domain.exception.OutOfRangeException          {@code fleet.out_of_range}
 * @throws com.airlinemanager.fleet.domain.exception.RunwayTooShortException      {@code fleet.runway_too_short}
 * @throws com.airlinemanager.fleet.domain.exception.WeeklyHoursExceededException {@code fleet.weekly_hours_exceeded}
 * @throws com.airlinemanager.fleet.domain.exception.AircraftWornOutException     {@code fleet.aircraft_worn_out}
 * @throws com.airlinemanager.fleet.domain.exception.AirportsUnavailableException {@code fleet.airports_unavailable}
 */
public interface AssignAircraftUseCase {

    AircraftView assign(AssignAircraftCommand command);
}
