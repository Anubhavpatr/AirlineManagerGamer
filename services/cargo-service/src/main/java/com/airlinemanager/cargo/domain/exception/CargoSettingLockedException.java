package com.airlinemanager.cargo.domain.exception;

import com.airlinemanager.cargo.domain.model.CargoServiceId;
import com.airlinemanager.cargo.domain.model.ServiceSide;
import com.airlinemanager.domaincore.DomainException;

/** This end of the service still needs its research (409). */
public class CargoSettingLockedException extends DomainException {

    public static final String CODE = "cargo.setting_locked";

    public CargoSettingLockedException(CargoServiceId serviceId, ServiceSide side) {
        super(CODE, serviceId + " " + side + " still needs its cargo research");
    }
}
