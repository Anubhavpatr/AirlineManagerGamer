package com.airlinemanager.staff.application.port.out;

import com.airlinemanager.staff.domain.model.PayrollCursor;
import com.airlinemanager.staff.domain.model.PayrollDay;
import com.airlinemanager.staff.domain.model.PlayerId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@link PayrollCursor} rows and their {@link PayrollDay}s. */
public interface PayrollRepository {

    /** {@code INSERT … ON CONFLICT DO NOTHING} (created with the workforce). */
    boolean insertIfAbsent(PayrollCursor cursor);

    /**
     * Payroll job claim: cursors with {@code last_paid_game_day} before {@code lastCompleteDay} (or none yet), player
     * id after {@code after} ({@code null}: from the start), by player id, at most {@code limit},
     * {@code FOR UPDATE SKIP LOCKED}.
     */
    List<PlayerId> claimDueSkipLocked(PlayerId after, LocalDate lastCompleteDay, int limit);

    /** The cursor row {@code FOR UPDATE SKIP LOCKED}: empty if absent or held by another transaction. */
    Optional<PayrollCursor> findForUpdateSkipLocked(PlayerId playerId);

    /** {@code PESSIMISTIC_WRITE} on the cursor row. */
    Optional<PayrollCursor> findForUpdate(PlayerId playerId);

    void save(PayrollCursor cursor);

    /** Inserts a day (primary key {@code (player_id, game_day)}: the backstop against paying a day twice). */
    void insertDay(PayrollDay day);

    void saveDay(PayrollDay day);

    /** Read of the day (call it under the cursor row lock). */
    Optional<PayrollDay> findDayByRequestId(UUID requestId);

    /** The player whose payroll day sent {@code requestId} (scalar plain read). */
    Optional<PlayerId> findPlayerByDayRequestId(UUID requestId);

    /** Plain read of the cursor. */
    Optional<PayrollCursor> find(PlayerId playerId);
}
