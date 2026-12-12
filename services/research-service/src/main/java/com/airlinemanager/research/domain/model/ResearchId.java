package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.regex.Pattern;

/** The id of a research item of the tree, e.g. {@code GEN-LAB-2} or {@code AIR-MR-200}. */
public record ResearchId(String value) {

    public static final String INVALID = "research.invalid_research_id";
    private static final Pattern FORMAT = Pattern.compile("[A-Z0-9][A-Z0-9-]{0,39}");

    public ResearchId {
        Preconditions.requireNonNull(value, INVALID, "Research id is required");
        Preconditions.require(FORMAT.matcher(value).matches(), INVALID, "Malformed research id");
    }

    public static ResearchId of(String value) {
        if (value == null) {
            throw new InvariantViolationException(INVALID, "Research id is required");
        }
        return new ResearchId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
