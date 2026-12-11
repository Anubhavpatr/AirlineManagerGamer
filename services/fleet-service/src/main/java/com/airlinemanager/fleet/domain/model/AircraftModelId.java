package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** Short code of an aircraft model, e.g. {@code KS-40}: two to four capital letters, a dash, two to four digits. */
public record AircraftModelId(String code) {

    public static final String INVALID = "fleet.invalid_model_id";

    public AircraftModelId {
        Preconditions.require(code != null && code.matches("[A-Z]{2,4}-[0-9]{2,4}"), INVALID,
                "Model id must look like KS-40");
    }

    @Override
    public String toString() {
        return code;
    }
}
