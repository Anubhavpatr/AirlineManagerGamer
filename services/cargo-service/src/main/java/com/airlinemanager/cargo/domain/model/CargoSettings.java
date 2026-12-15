package com.airlinemanager.cargo.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** The six settings of one player on one game day; a missing service is 0. */
public record CargoSettings(Map<CargoServiceId, Integer> settings) {

    public static final String INVALID = "cargo.invalid_settings";
    public static final int NEUTRAL_POINTS = 500;
    public static final int MAX_POINTS = 1_000;
    public static final CargoSettings NEUTRAL = new CargoSettings(Map.of());

    public CargoSettings {
        Preconditions.requireNonNull(settings, INVALID, "settings are required");
        EnumMap<CargoServiceId, Integer> copy = new EnumMap<>(CargoServiceId.class);
        for (CargoServiceId id : CargoServiceId.values()) {
            int s = settings.getOrDefault(id, 0);
            Preconditions.require(CargoServiceCatalogue.isValidSetting(s), INVALID, id + " setting must be -2..2");
            copy.put(id, s);
        }
        settings = Collections.unmodifiableMap(copy);
    }

    public int of(CargoServiceId id) {
        return settings.get(id);
    }

    /** {@code clamp(500 + Σ setting × pointsPerStep, 0, 1,000)} over the characteristic's services. */
    public int points(CargoCharacteristic characteristic) {
        int points = NEUTRAL_POINTS;
        for (CargoService service : CargoServiceCatalogue.ALL) {
            if (service.characteristic() == characteristic) {
                points += of(service.serviceId()) * service.pointsPerStep();
            }
        }
        return Math.max(0, Math.min(MAX_POINTS, points));
    }

    /** What the specialised services cost in passenger demand: 0..400 basis points. */
    public int passengerDemandPenaltyBp() {
        int penalty = 0;
        for (CargoService service : CargoServiceCatalogue.ALL) {
            penalty += Math.max(0, of(service.serviceId())) * service.passengerDemandPerStepBp();
        }
        return penalty;
    }

    /** CASH per tonne carried: each positive step costs 1, each negative one saves 1, never below 0. */
    public int costPerTonne() {
        return Math.max(0, settings.values().stream().mapToInt(Integer::intValue).sum());
    }
}
