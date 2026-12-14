package com.airlinemanager.progression.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The allocation would pass the cap of a characteristic (409). */
public class CharacteristicCapException extends DomainException {

    public static final String CODE = "progression.characteristic_cap";

    public CharacteristicCapException(String message) {
        super(CODE, message);
    }
}
