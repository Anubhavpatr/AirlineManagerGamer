package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.application.port.in.AircraftView;

/**
 * One aircraft. {@code status}: {@code PENDING_PAYMENT | IN_DELIVERY | IN_SERVICE | CANCELLED | SOLD};
 * {@code assignment}, {@code pendingCheck}, {@code deliveredAt}, {@code cancelReason} and
 * {@code deliveryDueAt} (set only while {@code IN_DELIVERY}, ADR 0020) are {@code null} when not applicable.
 * Times ISO-8601 UTC.
 */
record AircraftResponse(String aircraftId, String modelId, String modelName, String registration, String status,
                        int economy, int business, int first, int wearPercent, int ageBand, Assignment assignment,
                        String pendingCheck, long price, String orderedAt, String deliveredAt, String cancelReason,
                        String deliveryDueAt) {

    record Assignment(String routeId, int weeklyRotations) {
    }

    static AircraftResponse from(AircraftView a) {
        return new AircraftResponse(a.aircraftId().toString(), a.modelId(), a.modelName(), a.registration(),
                a.status().name(), a.cabin().economy(), a.cabin().business(), a.cabin().first(), a.wearPercent(),
                a.ageBand(),
                a.assignment() == null ? null
                        : new Assignment(a.assignment().routeId().toString(), a.assignment().weeklyRotations()),
                a.pendingCheck() == null ? null : a.pendingCheck().name(), a.price(), a.orderedAt().toString(),
                a.deliveredAt() == null ? null : a.deliveredAt().toString(), a.cancelReason(),
                a.deliveryDueAt() == null ? null : a.deliveryDueAt().toString());
    }
}
