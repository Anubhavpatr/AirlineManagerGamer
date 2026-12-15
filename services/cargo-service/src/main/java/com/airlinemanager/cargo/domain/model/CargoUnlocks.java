package com.airlinemanager.cargo.domain.model;

import com.airlinemanager.cargo.domain.exception.CargoNotUnlockedException;

import java.util.Set;

/** Everything research has opened for one player. */
public record CargoUnlocks(Set<String> refs) {

    public static final CargoUnlocks NONE = new CargoUnlocks(Set.of());

    public CargoUnlocks {
        refs = Set.copyOf(refs);
    }

    /** The player may use cargo. */
    public boolean cargo() {
        return refs.contains(CargoUnlock.CARGO);
    }

    public boolean has(CargoServiceId serviceId, ServiceSide side) {
        return refs.contains(CargoUnlock.ref(serviceId, side));
    }

    /** @throws CargoNotUnlockedException until research has opened cargo */
    public void requireCargo() {
        if (!cargo()) {
            throw new CargoNotUnlockedException();
        }
    }
}
