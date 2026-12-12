package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.research.domain.event.LabCreditRequested;
import com.airlinemanager.research.domain.event.LabDebitRequested;
import com.airlinemanager.research.domain.event.LabRefundRequested;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * One Lab conversion of spare R$ into CASH (ADR 0026), a saga with the wallet:
 *
 * <pre>
 * request ─► PAYMENT_PENDING ──confirmDebit──► CREDIT_PENDING (CASH credit asked) ──confirmCredit──► COMPLETED
 *                 ├──rejectDebit─────────────► CANCELLED
 *                 └──cancelIfPaymentOverdue──► CANCELLED ──late confirmDebit──► R$ refund (research.refund), once
 * </pre>
 *
 * The rate and the CASH amount are fixed when the conversion is requested. Both requests use reason
 * {@code lab.convert}; ids are UUID v5 of {@code lab:<conversionId>:debit|credit}.
 */
public final class LabConversion extends AggregateRoot<ConversionId> {

    public static final String INVALID = "research.invalid_lab_conversion";
    public static final String REQUEST_MISMATCH = "research.request_mismatch";
    public static final String PAYMENT_TIMEOUT = "research.payment_timeout";

    private final ConversionId id;
    private final PlayerId playerId;
    private final LocalDate gameDay;
    private final long rp;
    private final int ratePerMille;
    private final long cash;
    private final RequestId debitRequestId;
    private final RequestId creditRequestId;
    private final Instant requestedAt;
    private LabStatus status;
    private RequestId refundRequestId;
    private String cancelReason;
    private Instant completedAt;
    private Instant cancelledAt;

    private LabConversion(ConversionId id, PlayerId playerId, LocalDate gameDay, long rp, int ratePerMille, long cash,
                          LabStatus status, RequestId debitRequestId, RequestId creditRequestId,
                          RequestId refundRequestId, String cancelReason, Instant requestedAt, Instant completedAt,
                          Instant cancelledAt) {
        this.id = Preconditions.requireNonNull(id, INVALID, "id is required");
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.gameDay = Preconditions.requireNonNull(gameDay, INVALID, "gameDay is required");
        Preconditions.require(rp > 0, INVALID, "rp is positive");
        Preconditions.require(cash == LabRate.cashFor(rp, ratePerMille), INVALID, "cash = floor(rp × rate / 1000)");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        this.debitRequestId = Preconditions.requireNonNull(debitRequestId, INVALID, "debitRequestId is required");
        this.creditRequestId = Preconditions.requireNonNull(creditRequestId, INVALID, "creditRequestId is required");
        this.requestedAt = Preconditions.requireNonNull(requestedAt, INVALID, "requestedAt is required");
        Preconditions.require((status == LabStatus.CANCELLED) == (cancelReason != null), INVALID,
                "Exactly the cancelled conversions have a reason");
        Preconditions.require((status == LabStatus.COMPLETED) == (completedAt != null), INVALID,
                "Exactly the completed conversions have completedAt");
        Preconditions.require(refundRequestId == null || status == LabStatus.CANCELLED, INVALID,
                "Only a cancelled conversion is refunded");
        this.rp = rp;
        this.ratePerMille = ratePerMille;
        this.cash = cash;
        this.refundRequestId = refundRequestId;
        this.cancelReason = cancelReason;
        this.completedAt = completedAt;
        this.cancelledAt = cancelledAt;
    }

    /**
     * Converts {@code rp} R$ at {@code gameDay}'s rate. The caller has checked the one-per-day limit.
     *
     * @throws com.airlinemanager.research.domain.exception.LabAmountOutOfRangeException outside the range
     */
    public static LabConversion request(ConversionId id, PlayerId playerId, LocalDate gameDay, long rp, int labLevel,
                                        LabLimits limits, Instant now) {
        Preconditions.requireNonNull(limits, INVALID, "limits are required");
        limits.requireWithin(rp, labLevel);
        int rate = LabRate.perMille(gameDay);
        LabConversion conversion = new LabConversion(id, playerId, gameDay, rp, rate, LabRate.cashFor(rp, rate),
                LabStatus.PAYMENT_PENDING, ResearchRequestIds.labDebit(id), ResearchRequestIds.labCredit(id), null,
                null, now, null, null);
        conversion.registerEvent(new LabDebitRequested(UUID.randomUUID(), now, id, playerId,
                conversion.debitRequestId, rp));
        return conversion;
    }

    /** Rehydrates from persistence. Records no events. */
    public static LabConversion restore(ConversionId id, PlayerId playerId, LocalDate gameDay, long rp, int ratePerMille,
                                        long cash, LabStatus status, RequestId debitRequestId,
                                        RequestId creditRequestId, RequestId refundRequestId, String cancelReason,
                                        Instant requestedAt, Instant completedAt, Instant cancelledAt) {
        return new LabConversion(id, playerId, gameDay, rp, ratePerMille, cash, status, debitRequestId,
                creditRequestId, refundRequestId, cancelReason, requestedAt, completedAt, cancelledAt);
    }

    /**
     * The wallet took the R$: from {@code PAYMENT_PENDING} the CASH credit is requested; after a
     * cancellation the R$ are refunded once; otherwise nothing changes.
     */
    public PaymentOutcome confirmDebit(RequestId answered, Instant now) {
        requireRequest(answered, debitRequestId);
        return switch (status) {
            case PAYMENT_PENDING -> {
                status = LabStatus.CREDIT_PENDING;
                if (cash == 0) {
                    yield complete(now); // never with the configured minimum, kept for safety
                }
                registerEvent(new LabCreditRequested(UUID.randomUUID(), now, id, playerId, creditRequestId, cash));
                yield PaymentOutcome.APPLIED;
            }
            case CANCELLED -> {
                if (refundRequestId != null) {
                    yield PaymentOutcome.NO_CHANGE;
                }
                refundRequestId = ResearchRequestIds.labRefund(id);
                registerEvent(new LabRefundRequested(UUID.randomUUID(), now, id, playerId, refundRequestId, rp));
                yield PaymentOutcome.REFUND_REQUESTED;
            }
            case CREDIT_PENDING, COMPLETED -> PaymentOutcome.NO_CHANGE;
        };
    }

    /** The wallet refused the R$: from {@code PAYMENT_PENDING} the conversion is cancelled. */
    public PaymentOutcome rejectDebit(RequestId answered, String reason, Instant now) {
        requireRequest(answered, debitRequestId);
        Preconditions.requireNonBlank(reason, INVALID, "A rejection reason is required");
        if (status != LabStatus.PAYMENT_PENDING) {
            return PaymentOutcome.NO_CHANGE;
        }
        cancel(reason, now);
        return PaymentOutcome.REJECTED;
    }

    /** The wallet credited the CASH: {@code COMPLETED}. */
    public PaymentOutcome confirmCredit(RequestId answered, Instant now) {
        requireRequest(answered, creditRequestId);
        if (status != LabStatus.CREDIT_PENDING) {
            return PaymentOutcome.NO_CHANGE;
        }
        return complete(now);
    }

    public boolean isPaymentOverdue(Instant now, Duration timeout) {
        return status == LabStatus.PAYMENT_PENDING && !requestedAt.plus(timeout).isAfter(now);
    }

    /** Cancels with {@value #PAYMENT_TIMEOUT} if the R$ debit is overdue; {@code true} if cancelled. */
    public boolean cancelIfPaymentOverdue(Instant now, Duration timeout) {
        if (!isPaymentOverdue(now, timeout)) {
            return false;
        }
        cancel(PAYMENT_TIMEOUT, now);
        return true;
    }

    public boolean isOwnedBy(PlayerId player) {
        return playerId.equals(player);
    }

    /** Counts toward the one-conversion-per-game-day limit (a cancelled one does not). */
    public boolean countsTowardDailyLimit() {
        return status != LabStatus.CANCELLED;
    }

    private PaymentOutcome complete(Instant now) {
        status = LabStatus.COMPLETED;
        completedAt = now;
        return PaymentOutcome.APPLIED;
    }

    private void cancel(String reason, Instant now) {
        status = LabStatus.CANCELLED;
        cancelReason = reason;
        cancelledAt = now;
    }

    private void requireRequest(RequestId answered, RequestId expected) {
        if (!expected.equals(answered)) {
            throw new InvariantViolationException(REQUEST_MISMATCH,
                    "Request " + answered + " does not belong here in conversion " + id);
        }
    }

    @Override
    public ConversionId id() { return id; }
    public PlayerId playerId() { return playerId; }
    public LocalDate gameDay() { return gameDay; }
    public long rp() { return rp; }
    public int ratePerMille() { return ratePerMille; }
    public long cash() { return cash; }
    public LabStatus status() { return status; }
    public RequestId debitRequestId() { return debitRequestId; }
    public RequestId creditRequestId() { return creditRequestId; }
    public Optional<RequestId> refundRequestId() { return Optional.ofNullable(refundRequestId); }
    public Optional<String> cancelReason() { return Optional.ofNullable(cancelReason); }
    public Instant requestedAt() { return requestedAt; }
    public Optional<Instant> completedAt() { return Optional.ofNullable(completedAt); }
    public Optional<Instant> cancelledAt() { return Optional.ofNullable(cancelledAt); }
}
