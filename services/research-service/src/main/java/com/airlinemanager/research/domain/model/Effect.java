package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.regex.Pattern;

/** One effect of a research: {@code ref} and {@code value} are set exactly when the kind has them. */
public record Effect(EffectKind kind, String ref, Long value) {

    public static final String INVALID = "research.invalid_effect";
    private static final Pattern SERVICE_REF = Pattern.compile("[A-Z][A-Z_]*:(PREMIUM|BUDGET)");

    public Effect {
        Preconditions.requireNonNull(kind, INVALID, "Effect kind is required");
        Preconditions.require(kind.hasRef() == (ref != null && !ref.isBlank()), INVALID,
                kind + (kind.hasRef() ? " needs a ref" : " has no ref"));
        Preconditions.require(kind.hasValue() == (value != null), INVALID,
                kind + (kind.hasValue() ? " needs a value" : " has no value"));
        Preconditions.require(value == null || value >= 0, INVALID, "Effect values are not negative");
        Preconditions.require((kind != EffectKind.SERVICE_UNLOCK && kind != EffectKind.CARGO_SERVICE_UNLOCK)
                        || SERVICE_REF.matcher(ref).matches(), INVALID,
                "A service unlock ref is <SERVICE_ID>:PREMIUM or <SERVICE_ID>:BUDGET");
    }

    public static Effect of(EffectKind kind, String ref, Long value) {
        return new Effect(kind, ref, value);
    }

    /** The same effect with another value (totals). */
    public Effect withValue(long newValue) {
        return new Effect(kind, ref, newValue);
    }
}
