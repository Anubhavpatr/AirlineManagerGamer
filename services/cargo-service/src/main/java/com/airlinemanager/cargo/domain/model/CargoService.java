package com.airlinemanager.cargo.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * One cargo service of the catalogue.
 *
 * @param pointsPerStep            points a setting step adds to {@code characteristic}
 * @param passengerDemandPerStepBp passenger demand each positive step costs, in basis points (0: not specialised)
 */
public record CargoService(CargoServiceId serviceId, CargoServiceGroup group, CargoCharacteristic characteristic,
                           int pointsPerStep, int passengerDemandPerStepBp) {

    public static final String INVALID = "cargo.invalid_service";

    public CargoService {
        Preconditions.requireNonNull(serviceId, INVALID, "serviceId is required");
        Preconditions.requireNonNull(group, INVALID, "group is required");
        Preconditions.requireNonNull(characteristic, INVALID, "characteristic is required");
        Preconditions.require(pointsPerStep > 0, INVALID, "pointsPerStep must be positive");
        Preconditions.require(passengerDemandPerStepBp >= 0, INVALID, "passengerDemandPerStepBp must not be negative");
    }
}
