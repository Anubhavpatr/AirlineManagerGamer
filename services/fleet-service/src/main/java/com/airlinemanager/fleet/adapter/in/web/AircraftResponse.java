package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.application.port.in.AircraftView;

import java.math.BigDecimal;
import java.util.List;

/**
 * One aircraft. {@code status}: {@code PENDING_PAYMENT | IN_SERVICE | CANCELLED}; {@code assignment},
 * {@code pendingCheck}, {@code deliveredAt} and {@code cancelReason} are {@code null} when not applicable.
 * Times ISO-8601 UTC. The weekly calendar (ADR 0021): {@code departures} are sorted minutes of the
 * week ({@code []} when unassigned), {@code roundTripMinutes} the length of each block ({@code null}
 * when unassigned), {@code utilisation} the share of the week flown in percent, two decimals.
 */
record AircraftResponse(String aircraftId, String modelId, String modelName, String registration, String status,
                        int economy, int business, int first, int wearPercent, int ageBand, Assignment assignment,
                        String pendingCheck, long price, String orderedAt, String deliveredAt, String cancelReason,
                        List<Integer> departures, Long roundTripMinutes, BigDecimal utilisation) {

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
                a.departures(), a.roundTripMinutes(), BigDecimal.valueOf(a.utilisationBasisPoints(), 2));
    }
}
