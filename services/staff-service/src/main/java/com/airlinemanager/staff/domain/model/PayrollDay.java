package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * The payroll debit of one player's game day (child of {@link PayrollCursor}; table {@code payroll_day}, primary
 * key {@code (player_id, game_day)}: a day is paid at most once). {@code amount} = the day's payroll plus what
 * was carried from refused days.
 */
public final class PayrollDay {

    public static final String INVALID = "staff.invalid_payroll_day";

    private final PlayerId playerId;
    private final LocalDate gameDay;
    private final UUID requestId;
    private final long amount;
    private final Instant requestedAt;
    private PayrollDayStatus status;
    private Instant resolvedAt;

    private PayrollDay(PlayerId playerId, LocalDate gameDay, UUID requestId, long amount, Instant requestedAt,
                       PayrollDayStatus status, Instant resolvedAt) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.gameDay = Preconditions.requireNonNull(gameDay, INVALID, "gameDay is required");
        this.requestId = Preconditions.requireNonNull(requestId, INVALID, "requestId is required");
        Preconditions.require(requestId.equals(StaffRequestIds.payroll(playerId, gameDay)), INVALID,
                "the request id is derived from player and day");
        Preconditions.require(amount > 0, INVALID, "amount must be positive");
        this.requestedAt = Preconditions.requireNonNull(requestedAt, INVALID, "requestedAt is required");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        Preconditions.require((status == PayrollDayStatus.PENDING) == (resolvedAt == null), INVALID,
                "exactly a pending day is unresolved");
        this.amount = amount;
        this.resolvedAt = resolvedAt;
    }

    static PayrollDay request(PlayerId playerId, LocalDate gameDay, long amount, Instant now) {
        return new PayrollDay(playerId, gameDay, StaffRequestIds.payroll(playerId, gameDay), amount, now,
                PayrollDayStatus.PENDING, null);
    }

    public static PayrollDay restore(PlayerId playerId, LocalDate gameDay, UUID requestId, long amount,
                                     Instant requestedAt, PayrollDayStatus status, Instant resolvedAt) {
        return new PayrollDay(playerId, gameDay, requestId, amount, requestedAt, status, resolvedAt);
    }

    void end(PayrollDayStatus outcome, Instant now) {
        status = outcome;
        resolvedAt = now;
    }

    public PlayerId playerId() { return playerId; }
    public LocalDate gameDay() { return gameDay; }
    public UUID requestId() { return requestId; }
    public long amount() { return amount; }
    public Instant requestedAt() { return requestedAt; }
    public PayrollDayStatus status() { return status; }
    public Optional<Instant> resolvedAt() { return Optional.ofNullable(resolvedAt); }
}
