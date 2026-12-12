package com.airlinemanager.banking.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.Optional;
import java.util.regex.Pattern;

/** A bank's code, e.g. {@code MINIBANK} (upper-case letters, as seeded in V1). */
public record BankId(String code) {

    public static final String INVALID = "banking.invalid_bank_id";
    private static final Pattern FORMAT = Pattern.compile("^[A-Z]{2,20}$");

    public BankId {
        Preconditions.require(code != null && FORMAT.matcher(code).matches(), INVALID,
                "A bank id is 2 to 20 upper-case letters");
    }

    /** Lenient parse for foreign input (event refs, query params): empty when it cannot be a bank id. */
    public static Optional<BankId> tryParse(String raw) {
        if (raw == null || !FORMAT.matcher(raw.strip()).matches()) {
            return Optional.empty();
        }
        return Optional.of(new BankId(raw.strip()));
    }

    @Override
    public String toString() {
        return code;
    }
}
