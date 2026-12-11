package com.airlinemanager.domaincore;

/** Guard helpers for value objects and aggregates. Failures carry a stable error code. */
public final class Preconditions {

    private Preconditions() {
    }

    public static void require(boolean condition, String code, String message) {
        if (!condition) {
            throw new InvariantViolationException(code, message);
        }
    }

    public static <T> T requireNonNull(T value, String code, String message) {
        require(value != null, code, message);
        return value;
    }

    public static String requireNonBlank(String value, String code, String message) {
        require(value != null && !value.isBlank(), code, message);
        return value;
    }
}
