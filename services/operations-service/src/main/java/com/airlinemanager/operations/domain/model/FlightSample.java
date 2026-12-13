package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * What one aircraft flew on one game day, as the characteristics read it (round 9 brief, B4): its cabin,
 * the departures that day, its weekly departures and round trip (for the utilisation), and the route's
 * fares valid at the start of the day with their reference fares.
 *
 * @param roundTripMinutes game minutes of one rotation, {@code null} when the assignment did not say
 */
public record FlightSample(Seats seats, int cabinUnits, int departures, int departuresPerWeek,
                           Integer roundTripMinutes, Fares fares, Fares reference) {

    public FlightSample {
        Preconditions.requireNonNull(seats, FlownSegment.INVALID, "seats are required");
        Preconditions.require(cabinUnits >= 0 && departures >= 0 && departuresPerWeek >= 0, FlownSegment.INVALID,
                "counts must not be negative");
        Preconditions.require(roundTripMinutes == null || roundTripMinutes > 0, FlownSegment.INVALID,
                "roundTripMinutes must be positive");
        Preconditions.requireNonNull(fares, Fares.INVALID, "fares are required");
        Preconditions.requireNonNull(reference, Fares.INVALID, "reference fares are required");
    }

    /** Seats of {@code seatClass} flown that day (each way). */
    public long seatsFlown(SeatClass seatClass) {
        return (long) seats.of(seatClass) * departures;
    }
}
