package com.airlinemanager.cargo.domain.model;

import java.util.List;

import static com.airlinemanager.cargo.domain.model.CargoCharacteristic.COVERAGE;
import static com.airlinemanager.cargo.domain.model.CargoCharacteristic.TRANSIT;
import static com.airlinemanager.cargo.domain.model.CargoServiceGroup.COMMERCIAL;
import static com.airlinemanager.cargo.domain.model.CargoServiceGroup.HANDLING;

/**
 * The cargo services: a domain constant, not a table (round 13 brief C-c). Two groups, five settings with a neutral
 * middle, locked ends and specialised services that cost passenger demand come from the source; names, counts and
 * numbers are ours.
 */
public final class CargoServiceCatalogue {

    public static final int MIN_SETTING = -2;
    public static final int MAX_SETTING = 2;

    public static final List<CargoService> ALL = List.of(
            new CargoService(CargoServiceId.PRIORITY_RAMP, HANDLING, TRANSIT, 30, 0),
            new CargoService(CargoServiceId.COLD_CHAIN, HANDLING, COVERAGE, 25, 0),
            new CargoService(CargoServiceId.BONDED_WAREHOUSE, HANDLING, COVERAGE, 40, 100),
            new CargoService(CargoServiceId.BROKER_NETWORK, COMMERCIAL, COVERAGE, 30, 0),
            new CargoService(CargoServiceId.RATE_DESK, COMMERCIAL, TRANSIT, 25, 0),
            new CargoService(CargoServiceId.NIGHT_FREIGHTER_SLOTS, COMMERCIAL, TRANSIT, 40, 100));

    private CargoServiceCatalogue() {
    }

    public static boolean isValidSetting(int setting) {
        return setting >= MIN_SETTING && setting <= MAX_SETTING;
    }

    /** The ends, +2 and -2, need the side's research. */
    public static boolean isLocked(int setting) {
        return setting == MIN_SETTING || setting == MAX_SETTING;
    }
}
