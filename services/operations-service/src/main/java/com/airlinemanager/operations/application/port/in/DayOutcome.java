package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.RouteId;

import java.time.LocalDate;
import java.util.List;

/**
 * What one settlement mini transaction did for one player.
 *
 * @param from                first day settled or skipped (null for NOTHING_DUE and BUSY)
 * @param to                  last day settled or skipped
 * @param netAmount           settled day's net amount (SETTLED only)
 * @param routesWithoutMarket routes flown that day without a known market (left out, WARN)
 */
public record DayOutcome(Kind kind, LocalDate from, LocalDate to, long netAmount, List<RouteId> routesWithoutMarket) {

    public enum Kind {
        /** One day settled (its wallet request or DailyResultSettled is in the outbox). */
        SETTLED,
        /** Days beyond the catch-up limit skipped. */
        SKIPPED,
        /** Nothing due for this player. */
        NOTHING_DUE,
        /** The cursor row is held by another transaction (another instance, or a wallet answer). */
        BUSY
    }

    public static DayOutcome of(Kind kind) {
        return new DayOutcome(kind, null, null, 0, List.of());
    }

    /** The job goes on with the player after these. */
    public boolean progressed() {
        return kind == Kind.SETTLED || kind == Kind.SKIPPED;
    }
}
