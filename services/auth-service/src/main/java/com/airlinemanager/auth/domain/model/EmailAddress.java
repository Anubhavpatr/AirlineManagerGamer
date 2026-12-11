package com.airlinemanager.auth.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.regex.Pattern;

public record EmailAddress(String value) {

    public static final int MAX_LENGTH = 255;
    private static final Pattern SHAPE = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final String CODE = "identity.invalid_email";

    public EmailAddress {
        Preconditions.requireNonBlank(value, CODE, "Email address is required");
        Preconditions.require(value.length() <= MAX_LENGTH, CODE,
                "Email address must be at most " + MAX_LENGTH + " characters");
        Preconditions.require(SHAPE.matcher(value).matches(), CODE, "Email address is not valid");
    }

    @Override
    public String toString() {
        return value;
    }
}
