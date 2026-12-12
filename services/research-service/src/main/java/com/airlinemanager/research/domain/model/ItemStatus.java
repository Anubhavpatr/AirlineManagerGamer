package com.airlinemanager.research.domain.model;

/**
 * A research item's state for one player. {@code LOCKED} and {@code AVAILABLE} are derived from the
 * prerequisites; the other three are stored ({@code research_progress}).
 */
public enum ItemStatus {
    LOCKED, AVAILABLE, PAYMENT_PENDING, IN_PROGRESS, DONE;

    public boolean isActive() {
        return this == PAYMENT_PENDING || this == IN_PROGRESS;
    }
}
