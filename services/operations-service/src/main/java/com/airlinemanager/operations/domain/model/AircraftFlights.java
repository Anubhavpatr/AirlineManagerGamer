package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** What one aircraft flew on a route in one game day: its cabin, speed and the number of departures. */
public record AircraftFlights(AircraftId aircraftId, Seats seats, int cabinUnits, int cruiseKmh, long distanceKm,
                              int departures) {

    public AircraftFlights {
        Preconditions.requireNonNull(aircraftId, FlownSegment.INVALID, "aircraftId is required");
        Preconditions.requireNonNull(seats, FlownSegment.INVALID, "seats are required");
        Preconditions.require(departures >= 0, FlownSegment.INVALID, "departures must not be negative");
    }

    public static AircraftFlights of(FlownSegment segment, int departures) {
        return new AircraftFlights(segment.aircraftId(), segment.seats(), segment.cabinUnits(), segment.cruiseKmh(),
                segment.distanceKm(), departures);
    }

    /** Seats of {@code seatClass} offered each way by these departures. */
    public long offered(SeatClass seatClass) {
        return (long) seats.of(seatClass) * departures;
    }
}
