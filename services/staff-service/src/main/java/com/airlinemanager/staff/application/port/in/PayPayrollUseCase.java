package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.PlayerId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * The daily payroll (round 10 brief, A), driven by the {@code staff.payroll} job: claim players behind the last
 * complete game day in batches, then one mini transaction per player and day.
 */
public interface PayPayrollUseCase {

    /** At most this many players per claim (ADR 0019). */
    int MAX_BATCH = 25;

    /** What one mini transaction did. {@code day}: the day paid (null unless {@code PAID} or {@code ZERO}). */
    record DayOutcome(Kind kind, LocalDate day, long amount, long skipped) {

        public enum Kind {
            /** The day's debit is in the outbox. */
            PAID,
            /** The day cost nothing (no staff, nothing carried): the cursor advanced. */
            ZERO,
            NOTHING_DUE,
            /** The cursor row is held by another transaction. */
            BUSY
        }

        public static DayOutcome of(Kind kind) {
            return new DayOutcome(kind, null, 0, 0);
        }
    }

    /** The last complete game day by the cached clock; empty while the game has not started. */
    Optional<LocalDate> lastCompleteGameDay();

    /** Short transaction: claims due players after {@code after} ({@code null}: from the start), {@code FOR UPDATE SKIP LOCKED}. */
    List<PlayerId> claimDue(PlayerId after, LocalDate lastCompleteDay, int limit);

    /** One mini transaction: locks the cursor ({@code SKIP LOCKED}), re-checks in the domain, pays one day. */
    DayOutcome payNext(PlayerId playerId, LocalDate lastCompleteDay);
}
