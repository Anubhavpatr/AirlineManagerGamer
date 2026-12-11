package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.application.port.in.CheckRequestedView;

/** {@code 202} answer to a check request: done once the wallet pays {@code cost}. */
record CheckResponse(String aircraftId, String check, long cost) {

    static CheckResponse from(CheckRequestedView v) {
        return new CheckResponse(v.aircraftId().toString(), v.check().name(), v.cost());
    }
}
