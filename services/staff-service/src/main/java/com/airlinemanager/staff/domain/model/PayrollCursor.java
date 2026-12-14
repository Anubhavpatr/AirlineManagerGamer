package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.staff.domain.event.PayrollPaymentRequested;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * A player's daily payroll (ADR 0035, round 10 brief, A; source: payroll is a daily cost; numbers ours): the last
 * game day paid and the amount carried from refused days. The {@code staff.payroll} job pays one complete game day
 * per mini transaction: {@code amount = dailyPayroll + carriedUnpaid}, debited with {@code staff.payroll} when
 * positive. A refused debit is carried into the next day's request; nothing else happens in round 10 (no strike,
 * no penalty: ours).
 *
 * <p>Catch-up (like operations' settlement and progression's ranking): after game midnight the day that ended is
 * due; at most one older day is caught up, days before it are skipped (and logged by the job).
 */
public final class PayrollCursor extends AggregateRoot<PlayerId> {

    public static final String INVALID = "staff.invalid_payroll_cursor";
    public static final String REQUEST_MISMATCH = "staff.request_mismatch";

    private final PlayerId playerId;
    private LocalDate lastPaidGameDay;
    private long carriedUnpaid;

    private PayrollCursor(PlayerId playerId, LocalDate lastPaidGameDay, long carriedUnpaid) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.require(carriedUnpaid >= 0, INVALID, "carriedUnpaid must not be negative");
        this.lastPaidGameDay = lastPaidGameDay;
        this.carriedUnpaid = carriedUnpaid;
    }

    /**
     * The cursor of a new workforce: the day it starts on ({@code today}) is the first one paid, after it ends.
     * Without a known game day the first day paid is the last complete day the job sees.
     */
    public static PayrollCursor start(PlayerId playerId, Optional<LocalDate> today) {
        return new PayrollCursor(playerId, today.map(d -> d.minusDays(1)).orElse(null), 0);
    }

    public static PayrollCursor restore(PlayerId playerId, LocalDate lastPaidGameDay, long carriedUnpaid) {
        return new PayrollCursor(playerId, lastPaidGameDay, carriedUnpaid);
    }

    /**
     * @param lastCompleteDay the last complete game day
     * @return the day to pay next, or empty when {@code lastCompleteDay} is paid
     */
    public Optional<LocalDate> nextDay(LocalDate lastCompleteDay) {
        Preconditions.requireNonNull(lastCompleteDay, INVALID, "lastCompleteDay is required");
        if (lastPaidGameDay == null) {
            return Optional.of(lastCompleteDay);
        }
        if (!lastPaidGameDay.isBefore(lastCompleteDay)) {
            return Optional.empty();
        }
        LocalDate next = lastPaidGameDay.plusDays(1);
        LocalDate earliest = lastCompleteDay.minusDays(1);
        return Optional.of(next.isBefore(earliest) ? earliest : next);
    }

    /** Days skipped when paying {@code day} next (for the log). */
    public long skippedBefore(LocalDate day) {
        return lastPaidGameDay == null ? 0 : Math.max(0, day.toEpochDay() - lastPaidGameDay.toEpochDay() - 1);
    }

    /**
     * Pays the next due day (the job's domain re-check): {@code amount = dailyPayroll + carriedUnpaid}; when
     * positive, records the day's debit. The carried amount is cleared and the cursor advanced either way.
     *
     * @return the paid day, or empty when nothing was due or the amount was zero
     */
    public Optional<PayrollDay> payNext(LocalDate lastCompleteDay, long dailyPayroll, Instant now) {
        Preconditions.require(dailyPayroll >= 0, INVALID, "dailyPayroll must not be negative");
        Preconditions.requireNonNull(now, INVALID, "now is required");
        Optional<LocalDate> next = nextDay(lastCompleteDay);
        if (next.isEmpty()) {
            return Optional.empty();
        }
        LocalDate day = next.get();
        long amount = Math.addExact(dailyPayroll, carriedUnpaid);
        lastPaidGameDay = day;
        carriedUnpaid = 0;
        if (amount == 0) {
            return Optional.empty();
        }
        PayrollDay paid = PayrollDay.request(playerId, day, amount, now);
        registerEvent(new PayrollPaymentRequested(UUID.randomUUID(), now, playerId, paid.requestId(), day, amount));
        return Optional.of(paid);
    }

    /**
     * The wallet's answer to the debit of {@code day}: {@code DEBITED} → paid; {@code DEBIT_REJECTED} → refused,
     * its amount carried into the next day. Repeats and credits change nothing.
     */
    public AnswerOutcome applyAnswer(PayrollDay day, WalletAnswer answer, Instant now) {
        Preconditions.requireNonNull(day, INVALID, "day is required");
        Preconditions.requireNonNull(answer, INVALID, "answer is required");
        if (!day.playerId().equals(playerId)) {
            throw new InvariantViolationException(REQUEST_MISMATCH, "Payroll day " + day.gameDay() + " is not of "
                    + playerId);
        }
        if (day.status() != PayrollDayStatus.PENDING) {
            return AnswerOutcome.NO_CHANGE;
        }
        return switch (answer) {
            case DEBITED -> {
                day.end(PayrollDayStatus.PAID, now);
                yield AnswerOutcome.PAYROLL_PAID;
            }
            case DEBIT_REJECTED -> {
                day.end(PayrollDayStatus.REJECTED, now);
                carriedUnpaid = Math.addExact(carriedUnpaid, day.amount());
                yield AnswerOutcome.PAYROLL_CARRIED;
            }
            case CREDITED -> AnswerOutcome.NO_CHANGE;
        };
    }

    @Override
    public PlayerId id() { return playerId; }
    public PlayerId playerId() { return playerId; }
    public Optional<LocalDate> lastPaidGameDay() { return Optional.ofNullable(lastPaidGameDay); }
    public long carriedUnpaid() { return carriedUnpaid; }
}
