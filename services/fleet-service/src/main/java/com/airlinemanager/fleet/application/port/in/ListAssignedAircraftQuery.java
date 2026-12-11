package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;

import java.util.List;

/** Assigned aircraft in id order, a page at a time. Read without locks. */
public interface ListAssignedAircraftQuery {

    /** @param after last id of the previous page, {@code null} for the first */
    List<AircraftId> assignedAircraft(AircraftId after, int limit);
}
