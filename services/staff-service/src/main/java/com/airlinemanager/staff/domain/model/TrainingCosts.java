package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * The one-off cost per worker of each training step, whole CASH (round 12 brief T-c; ours): {@code ENTRY}
 * {@value #DEFAULT_ENTRY}, {@code PROFESSIONAL} {@value #DEFAULT_PROFESSIONAL}, {@code MANAGER}
 * {@value #DEFAULT_MANAGER}. Configured in {@code app.staff.training-cost.*}.
 */
public record TrainingCosts(long entry, long professional, long manager) {

    public static final String INVALID = "staff.invalid_training_costs";
    public static final long DEFAULT_ENTRY = 400;
    public static final long DEFAULT_PROFESSIONAL = 900;
    public static final long DEFAULT_MANAGER = 2_500;

    public TrainingCosts {
        Preconditions.require(entry > 0 && professional > 0 && manager > 0, INVALID, "training costs are positive");
    }

    public static TrainingCosts defaults() {
        return new TrainingCosts(DEFAULT_ENTRY, DEFAULT_PROFESSIONAL, DEFAULT_MANAGER);
    }

    /** The cost per worker of {@code step}. */
    public long perWorker(TrainingStep step) {
        Preconditions.requireNonNull(step, INVALID, "step is required");
        return switch (step) {
            case ENTRY -> entry;
            case PROFESSIONAL -> professional;
            case MANAGER -> manager;
        };
    }

    /** {@code workers × perWorker(step)}. */
    public long cost(TrainingStep step, int workers) {
        return Math.multiplyExact(workers, perWorker(step));
    }
}
