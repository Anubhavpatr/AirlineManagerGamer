package com.airlinemanager.cargo.adapter.out.messaging;

/** Payload of {@code cargo.CargoServicesChanged} v1. */
record CargoServicesChangedPayloadV1(String playerId, int passengerDemandPenaltyBp, String changedAt) {
}
