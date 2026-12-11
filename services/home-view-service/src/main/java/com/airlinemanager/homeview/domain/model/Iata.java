package com.airlinemanager.homeview.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.regex.Pattern;

/** An airport's IATA code: three upper-case letters A–Z. This service's own copy of the rule. */
public record Iata(String code) {

    public static final String INVALID = "home.invalid_iata";
    private static final Pattern FORMAT = Pattern.compile("[A-Z]{3}");

    public Iata {
        Preconditions.requireNonNull(code, INVALID, "IATA code is required");
        Preconditions.require(FORMAT.matcher(code).matches(), INVALID, "IATA code must be three letters A-Z");
    }

    @Override
    public String toString() {
        return code;
    }
}
