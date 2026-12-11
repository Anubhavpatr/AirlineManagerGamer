package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.application.port.in.AircraftView;

/** {@code 202} answer to an order: the aircraft waits for payment. {@code price}: whole CASH units. */
record OrderAircraftResponse(String aircraftId, String status, long price) {

    static OrderAircraftResponse from(AircraftView a) {
        return new OrderAircraftResponse(a.aircraftId().toString(), a.status().name(), a.price());
    }
}
