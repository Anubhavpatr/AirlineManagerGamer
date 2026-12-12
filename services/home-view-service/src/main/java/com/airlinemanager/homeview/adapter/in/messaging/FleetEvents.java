package com.airlinemanager.homeview.adapter.in.messaging;

/** What this service knows about the Fleet context's published language. Our own copy. */
public final class FleetEvents {

    public static final String AIRCRAFT_TOPIC = "fleet.aircraft.events.v1";
    public static final String AIRCRAFT_DELIVERED = "fleet.AircraftDelivered";
    public static final String AIRCRAFT_DELIVERY_SCHEDULED = "fleet.AircraftDeliveryScheduled";
    public static final String AIRCRAFT_SOLD = "fleet.AircraftSold";
    public static final String AIRCRAFT_ASSIGNED = "fleet.AircraftAssigned";
    public static final String AIRCRAFT_UNASSIGNED = "fleet.AircraftUnassigned";

    private FleetEvents() {
    }
}
