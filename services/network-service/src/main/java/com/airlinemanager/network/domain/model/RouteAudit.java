package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.network.domain.event.AuditPaymentRequested;
import com.airlinemanager.network.domain.event.AuditRefundRequested;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A paid look at a possible route from one of the player's hubs (ADR 0015). The fee is paid through
 * the wallet like a route; when it is confirmed the audit computes its {@link AuditResult} from the
 * airport snapshots taken at request time and the route quote at that moment:
 *
 * <pre>
 * request ─► PENDING_PAYMENT ──confirmPayment──► COMPLETED
 *                  ├──rejectPayment──────────► CANCELLED
 *                  └──cancelIfPaymentOverdue─► CANCELLED
 * </pre>
 *
 * Audits publish no integration events, only the wallet requests.
 */
public final class RouteAudit extends AggregateRoot<AuditId> {

    public static final String REQUEST_MISMATCH = "network.request_mismatch";
    private static final String INVALID = "network.invalid_audit";

    private final AuditId id;
    private final PlayerId playerId;
    private final HubId hubId;
    private final AirportMarket origin;
    private final AirportMarket destination;
    private final long distanceKm;
    private final Money cost;
    private final RequestId debitRequestId;
    private final Instant requestedAt;
    private AuditStatus status;
    private CancelReason cancelReason;
    private RequestId refundRequestId;
    private Instant completedAt;
    private Instant cancelledAt;
    private AuditResult result;

    private RouteAudit(AuditId id, PlayerId playerId, HubId hubId, AirportMarket origin, AirportMarket destination,
                       long distanceKm, Money cost, RequestId debitRequestId, AuditStatus status,
                       CancelReason cancelReason, RequestId refundRequestId, Instant requestedAt, Instant completedAt,
                       Instant cancelledAt, AuditResult result) {
        this.id = Preconditions.requireNonNull(id, INVALID, "id is required");
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.hubId = Preconditions.requireNonNull(hubId, INVALID, "hubId is required");
        this.origin = Preconditions.requireNonNull(origin, INVALID, "origin is required");
        this.destination = Preconditions.requireNonNull(destination, INVALID, "destination is required");
        Route.requireDifferent(origin.iata(), destination.iata());
        Preconditions.require(distanceKm >= 0, INVALID, "distanceKm must not be negative");
        this.distanceKm = distanceKm;
        this.cost = Preconditions.requireNonNull(cost, INVALID, "cost is required");
        Preconditions.require(cost.currency() == Currency.CASH && cost.amount() > 0, INVALID,
                "An audit costs CASH, more than nothing");
        this.debitRequestId = Preconditions.requireNonNull(debitRequestId, INVALID, "debitRequestId is required");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        this.requestedAt = Preconditions.requireNonNull(requestedAt, INVALID, "requestedAt is required");
        Preconditions.require((status == AuditStatus.CANCELLED) == (cancelReason != null), INVALID,
                "Exactly the cancelled audits have a cancel reason");
        Preconditions.require((status == AuditStatus.COMPLETED) == (result != null), INVALID,
                "Exactly the completed audits have a result");
        Preconditions.require(refundRequestId == null || status == AuditStatus.CANCELLED, INVALID,
                "Only a cancelled audit can have a refund");
        this.cancelReason = cancelReason;
        this.refundRequestId = refundRequestId;
        this.completedAt = completedAt;
        this.cancelledAt = cancelledAt;
        this.result = result;
    }

    /**
     * Requests an audit of the route from hub {@code hubId} (at {@code origin}) to {@code destination},
     * waiting for payment of the fee; records {@link AuditPaymentRequested} (reason {@code route.audit}).
     *
     * @throws com.airlinemanager.network.domain.exception.SameAirportException same airport twice
     * @throws com.airlinemanager.network.domain.exception.TooCloseException    under the minimum route distance
     */
    public static RouteAudit request(AuditId id, PlayerId playerId, HubId hubId, AirportMarket origin,
                                     AirportMarket destination, RoutePricing routePricing, AuditPricing auditPricing,
                                     RequestId debitRequestId, Instant now) {
        Preconditions.requireNonNull(origin, INVALID, "origin is required");
        Preconditions.requireNonNull(destination, INVALID, "destination is required");
        Preconditions.requireNonNull(routePricing, INVALID, "route pricing is required");
        Preconditions.requireNonNull(auditPricing, INVALID, "audit pricing is required");
        Route.requireDifferent(origin.iata(), destination.iata());
        long distanceKm = origin.location().distanceKmTo(destination.location());
        routePricing.requireFarEnough(origin.iata(), destination.iata(), distanceKm);
        Money fee = auditPricing.feeFor(destination);
        RouteAudit audit = new RouteAudit(id, playerId, hubId, origin, destination, distanceKm, fee, debitRequestId,
                AuditStatus.PENDING_PAYMENT, null, null, now, null, null, null);
        audit.registerEvent(new AuditPaymentRequested(UUID.randomUUID(), now, id, playerId, debitRequestId, fee));
        return audit;
    }

    /** Rehydrates from persistence. Records no events. */
    public static RouteAudit restore(AuditId id, PlayerId playerId, HubId hubId, AirportMarket origin,
                                     AirportMarket destination, long distanceKm, Money cost, RequestId debitRequestId,
                                     AuditStatus status, CancelReason cancelReason, RequestId refundRequestId,
                                     Instant requestedAt, Instant completedAt, Instant cancelledAt,
                                     AuditResult result) {
        return new RouteAudit(id, playerId, hubId, origin, destination, distanceKm, cost, debitRequestId, status,
                cancelReason, refundRequestId, requestedAt, completedAt, cancelledAt, result);
    }

    /**
     * The wallet took the fee for {@code requestId}. From {@code PENDING_PAYMENT} the audit completes
     * with its result: computed from the snapshots and {@code quoteNow}, the route quote at this moment.
     * A repeat changes nothing; after a cancellation the first late payment records
     * {@link AuditRefundRequested} under a new request id.
     *
     * @throws InvariantViolationException {@value #REQUEST_MISMATCH} if {@code requestId} is not this audit's
     */
    public PaymentOutcome confirmPayment(RequestId requestId, RouteQuote quoteNow, DemandEstimator estimator,
                                         Instant now) {
        requireOwnRequest(requestId);
        return switch (status) {
            case PENDING_PAYMENT -> {
                Preconditions.requireNonNull(quoteNow, INVALID, "The route quote is required");
                Preconditions.requireNonNull(estimator, INVALID, "The demand estimator is required");
                Preconditions.require(quoteNow.distanceKm() == distanceKm, INVALID, "The quote is for another route");
                result = AuditResult.compute(origin, destination, distanceKm, estimator, quoteNow);
                status = AuditStatus.COMPLETED;
                completedAt = now;
                yield PaymentOutcome.OPENED;
            }
            case CANCELLED -> {
                if (refundRequestId != null) {
                    yield PaymentOutcome.NO_CHANGE;
                }
                refundRequestId = RequestId.newId();
                registerEvent(new AuditRefundRequested(UUID.randomUUID(), now, id, playerId, refundRequestId, cost));
                yield PaymentOutcome.REFUND_REQUESTED;
            }
            case COMPLETED -> PaymentOutcome.NO_CHANGE;
        };
    }

    /**
     * The wallet refused the fee: from {@code PENDING_PAYMENT} the audit is cancelled; otherwise
     * nothing changes.
     *
     * @throws InvariantViolationException {@value #REQUEST_MISMATCH} if {@code requestId} is not this audit's
     */
    public PaymentOutcome rejectPayment(RequestId requestId, CancelReason reason, Instant now) {
        requireOwnRequest(requestId);
        Preconditions.requireNonNull(reason, CancelReason.INVALID, "Cancel reason is required");
        if (status != AuditStatus.PENDING_PAYMENT) {
            return PaymentOutcome.NO_CHANGE;
        }
        cancel(reason, now);
        return PaymentOutcome.CANCELLED;
    }

    public boolean isPaymentOverdue(Instant now, Duration timeout) {
        return status == AuditStatus.PENDING_PAYMENT && !requestedAt.plus(timeout).isAfter(now);
    }

    /** Cancels with {@link CancelReason#PAYMENT_TIMEOUT} if the payment is overdue; {@code true} if cancelled. */
    public boolean cancelIfPaymentOverdue(Instant now, Duration timeout) {
        if (!isPaymentOverdue(now, timeout)) {
            return false;
        }
        cancel(CancelReason.TIMEOUT, now);
        return true;
    }

    /** {@code true} while the fee is unanswered: the application only computes a quote then. */
    public boolean awaitsPayment() {
        return status == AuditStatus.PENDING_PAYMENT;
    }

    private void cancel(CancelReason reason, Instant now) {
        status = AuditStatus.CANCELLED;
        cancelReason = reason;
        cancelledAt = now;
    }

    private void requireOwnRequest(RequestId requestId) {
        if (!Objects.equals(debitRequestId, requestId)) {
            throw new InvariantViolationException(REQUEST_MISMATCH,
                    "Request " + requestId + " is not the payment request of audit " + id);
        }
    }

    public boolean isOwnedBy(PlayerId player) {
        return playerId.equals(player);
    }

    @Override
    public AuditId id() { return id; }
    public PlayerId playerId() { return playerId; }
    public HubId hubId() { return hubId; }
    public AirportMarket origin() { return origin; }
    public AirportMarket destination() { return destination; }
    public long distanceKm() { return distanceKm; }
    public Money cost() { return cost; }
    public RequestId debitRequestId() { return debitRequestId; }
    public AuditStatus status() { return status; }
    public Optional<CancelReason> cancelReason() { return Optional.ofNullable(cancelReason); }
    public Optional<RequestId> refundRequestId() { return Optional.ofNullable(refundRequestId); }
    public Instant requestedAt() { return requestedAt; }
    public Optional<Instant> completedAt() { return Optional.ofNullable(completedAt); }
    public Optional<Instant> cancelledAt() { return Optional.ofNullable(cancelledAt); }
    public Optional<AuditResult> result() { return Optional.ofNullable(result); }
}
