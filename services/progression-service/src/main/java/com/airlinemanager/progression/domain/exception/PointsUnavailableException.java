package com.airlinemanager.progression.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** More points than the unallocated pool holds (409). */
public class PointsUnavailableException extends DomainException {

    public static final String CODE = "progression.points_unavailable";

    public PointsUnavailableException(String message) {
        super(CODE, message);
    }
}
