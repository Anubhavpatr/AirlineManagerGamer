package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.application.port.in.AircraftView;

import java.math.BigDecimal;
import java.util.List;

/**
 * One aircraft. {@code status}: {@code PENDING_PAYMENT | IN_DELIVERY | IN_SERVICE | CANCELLED | SOLD};
 * {@code assignment}, {@code pendingCheck}, {@code deliveredAt}, {@code cancelReason} and
 * {@code deliveryDueAt} (set only while {@code IN_DELIVERY}, ADR 0020) are {@code null} when not applicable.
 * Times ISO-8601 UTC. The weekly calendar (ADR 0021): {@code departures} are sorted minutes of the
 * week ({@code []} when unassigned), {@code roundTripMinutes} the length of each block ({@code null}
 * when unassigned), {@code utilisation} the share of the week flown as a fraction 0..1, four decimals
 * ({@code rotations × roundTrip / 10,080}, the brief's formula; the UI shows it as a percentage).
 * Round 13 (additive, ADR 0045): {@code cargoTonnes}, above 0 for a freighter (all seats 0), else 0.
 */
record AircraftResponse(String aircraftId, String modelId, String modelName, String registration, String status,
                        int economy, int business, int first, int wearPercent, int ageBand, Assignment assignment,
                        String pendingCheck, long price, String orderedAt, String deliveredAt, String cancelReason,
                        String deliveryDueAt, List<Integer> departures, Long roundTripMinutes,
                        BigDecimal utilisation, int cargoTonnes) {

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
                a.deliveryDueAt() == null ? null : a.deliveryDueAt().toString(),
                a.departures(), a.roundTripMinutes(), BigDecimal.valueOf(a.utilisationBasisPoints(), 4),
                a.cargoTonnes());
    }
}
