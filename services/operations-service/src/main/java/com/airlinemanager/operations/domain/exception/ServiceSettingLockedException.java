package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSide;

/** ±2 of a service needs the matching research (409). */
public class ServiceSettingLockedException extends DomainException {

    public static final String CODE = "operations.setting_locked";

    public ServiceSettingLockedException(ServiceId serviceId, ServiceSide side) {
        super(CODE, "The " + side.name().toLowerCase() + " setting of " + serviceId + " needs research SRV-" + serviceId
                + "-" + side);
    }
}
