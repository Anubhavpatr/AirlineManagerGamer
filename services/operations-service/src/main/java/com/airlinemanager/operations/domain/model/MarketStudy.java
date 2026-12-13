package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.operations.domain.event.StudyPaymentRequested;
import com.airlinemanager.operations.domain.event.StudyRefundRequested;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A paid audit or simulation (ADR 0017), the same saga as the Network's round 4 audits:
 *
 * <pre>
 * request ─► PENDING_PAYMENT ──confirmPayment──► COMPLETED (result computed, game day recorded)
 *                  ├──rejectPayment──────────► CANCELLED
 *                  └──cancelIfPaymentOverdue─► CANCELLED ──late confirmPayment──► refund (study.refund), once
 * </pre>
 *
 * The fee is a {@code wallet.DebitRequested} with reason {@code route.study}. A simulation never
 * changes the market.
 */
public final class MarketStudy extends AggregateRoot<StudyId> {

    public static final String INVALID = "operations.invalid_study";
    public static final String REQUEST_MISMATCH = "operations.request_mismatch";
    public static final String PAYMENT_TIMEOUT = "operations.payment_timeout";

    private final StudyId id;
    private final PlayerId playerId;
    private final StudyKind kind;
    private final RouteId routeId;
    private final Iata from;
    private final Iata to;
    private final MarketTerms terms;
    private final Fares fares;
    private final long cost;
    private final long baseCost;
    private final int discountPercent;
    private final RequestId debitRequestId;
    private final Instant requestedAt;
    private StudyStatus status;
    private String cancelReason;
    private RequestId refundRequestId;
    private Instant completedAt;
    private Instant cancelledAt;
    private LocalDate gameDay;
    private StudyResult result;

    private MarketStudy(StudyId id, PlayerId playerId, StudyKind kind, RouteId routeId, Iata from, Iata to,
                        MarketTerms terms, Fares fares, long cost, long baseCost, int discountPercent,
                        RequestId debitRequestId, StudyStatus status, String cancelReason, RequestId refundRequestId,
                        Instant requestedAt, Instant completedAt, Instant cancelledAt, LocalDate gameDay,
                        StudyResult result) {
        this.id = Preconditions.requireNonNull(id, INVALID, "id is required");
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.kind = Preconditions.requireNonNull(kind, INVALID, "kind is required");
        this.from = Preconditions.requireNonNull(from, INVALID, "from is required");
        this.to = Preconditions.requireNonNull(to, INVALID, "to is required");
        this.terms = Preconditions.requireNonNull(terms, INVALID, "terms are required");
        Preconditions.require((kind == StudyKind.SIMULATION) == (routeId != null && fares != null), INVALID,
                "Exactly the simulations have a route and fares");
        Preconditions.require(cost > 0, INVALID, "A study costs more than nothing");
        Preconditions.require(baseCost >= cost, INVALID, "The fee before the discount is at least the fee");
        Preconditions.require(discountPercent >= 0 && discountPercent <= 100, INVALID, "A discount is 0 to 100 %");
        this.debitRequestId = Preconditions.requireNonNull(debitRequestId, INVALID, "debitRequestId is required");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        this.requestedAt = Preconditions.requireNonNull(requestedAt, INVALID, "requestedAt is required");
        Preconditions.require((status == StudyStatus.CANCELLED) == (cancelReason != null), INVALID,
                "Exactly the cancelled studies have a cancel reason");
        Preconditions.require((status == StudyStatus.COMPLETED) == (result != null && gameDay != null), INVALID,
                "Exactly the completed studies have a result and a game day");
        Preconditions.require(refundRequestId == null || status == StudyStatus.CANCELLED, INVALID,
                "Only a cancelled study can have a refund");
        Preconditions.require(result == null || (kind == StudyKind.AUDIT) == (result instanceof StudyResult.Audit),
                INVALID, "The result matches the kind");
        this.routeId = routeId;
        this.fares = fares;
        this.cost = cost;
        this.baseCost = baseCost;
        this.discountPercent = discountPercent;
        this.cancelReason = cancelReason;
        this.refundRequestId = refundRequestId;
        this.completedAt = completedAt;
        this.cancelledAt = cancelledAt;
        this.gameDay = gameDay;
        this.result = result;
    }

    /** A simulation of {@code fares} on the player's open route; the fares must be within their bounds. */
    public static MarketStudy requestSimulation(StudyId id, RouteMarket market, Fares fares, DemandModel demand,
                                                StudyPricing pricing, RequestId debitRequestId, Instant now) {
        return requestSimulation(id, market, fares, demand, pricing, StudyDiscount.NONE, debitRequestId, now);
    }

    /** As above, with the player's research {@code discount} on the fee (round 8, ADR 0028). */
    public static MarketStudy requestSimulation(StudyId id, RouteMarket market, Fares fares, DemandModel demand,
                                                StudyPricing pricing, StudyDiscount discount, RequestId debitRequestId,
                                                Instant now) {
        Preconditions.requireNonNull(market, INVALID, "market is required");
        Preconditions.requireNonNull(discount, INVALID, "discount is required");
        market.requireOpen();
        DemandModel.requireWithinBounds(fares, market.referenceFares(demand));
        long baseFee = pricing.simulationFee();
        MarketStudy study = new MarketStudy(id, market.playerId(), StudyKind.SIMULATION, market.routeId(), market.from(),
                market.to(), market.terms(), fares, discount.apply(baseFee), baseFee, discount.percent(), debitRequestId,
                StudyStatus.PENDING_PAYMENT, null, null, now, null, null, null, null);
        study.requestPayment(now);
        return study;
    }

    /** An audit of the pair {@code from → to}, from the World's airport data taken now. */
    public static MarketStudy requestAudit(StudyId id, PlayerId playerId, AirportSnapshot from, AirportSnapshot to,
                                           StudyPricing pricing, RequestId debitRequestId, Instant now) {
        return requestAudit(id, playerId, from, to, pricing, StudyDiscount.NONE, debitRequestId, now);
    }

    /** As above, with the player's research {@code discount} on the fee (round 8, ADR 0028). */
    public static MarketStudy requestAudit(StudyId id, PlayerId playerId, AirportSnapshot from, AirportSnapshot to,
                                           StudyPricing pricing, StudyDiscount discount, RequestId debitRequestId,
                                           Instant now) {
        Preconditions.requireNonNull(discount, INVALID, "discount is required");
        Preconditions.requireNonNull(from, INVALID, "from is required");
        Preconditions.requireNonNull(to, INVALID, "to is required");
        if (from.iata().equals(to.iata())) {
            throw new com.airlinemanager.operations.domain.exception.SameAirportException(from.iata());
        }
        MarketTerms terms = new MarketTerms(from.distanceKmTo(to), from.marketSize(), to.marketSize());
        long baseFee = pricing.auditFee(to.trafficStars());
        MarketStudy study = new MarketStudy(id, playerId, StudyKind.AUDIT, null, from.iata(), to.iata(), terms, null,
                discount.apply(baseFee), baseFee, discount.percent(), debitRequestId, StudyStatus.PENDING_PAYMENT, null,
                null, now, null, null, null, null);
        study.requestPayment(now);
        return study;
    }

    /** Rehydrates from persistence without a discount ({@code baseCost = cost}). Records no events. */
    public static MarketStudy restore(StudyId id, PlayerId playerId, StudyKind kind, RouteId routeId, Iata from, Iata to,
                                      MarketTerms terms, Fares fares, long cost, RequestId debitRequestId,
                                      StudyStatus status, String cancelReason, RequestId refundRequestId,
                                      Instant requestedAt, Instant completedAt, Instant cancelledAt, LocalDate gameDay,
                                      StudyResult result) {
        return restore(id, playerId, kind, routeId, from, to, terms, fares, cost, cost, 0, debitRequestId, status,
                cancelReason, refundRequestId, requestedAt, completedAt, cancelledAt, gameDay, result);
    }

    /** Rehydrates from persistence. Records no events. */
    public static MarketStudy restore(StudyId id, PlayerId playerId, StudyKind kind, RouteId routeId, Iata from, Iata to,
                                      MarketTerms terms, Fares fares, long cost, long baseCost, int discountPercent,
                                      RequestId debitRequestId, StudyStatus status, String cancelReason,
                                      RequestId refundRequestId, Instant requestedAt, Instant completedAt,
                                      Instant cancelledAt, LocalDate gameDay, StudyResult result) {
        return new MarketStudy(id, playerId, kind, routeId, from, to, terms, fares, cost, baseCost, discountPercent,
                debitRequestId, status, cancelReason, refundRequestId, requestedAt, completedAt, cancelledAt, gameDay,
                result);
    }

    private void requestPayment(Instant now) {
        registerEvent(new StudyPaymentRequested(UUID.randomUUID(), now, id, playerId, debitRequestId, cost));
    }

    /**
     * The wallet took the fee. From {@code PENDING_PAYMENT} the study completes: its result is computed
     * now with {@code estimator} ({@code supply}: the route's open segments, simulations only) and
     * {@code gameDay} is recorded. A repeat changes nothing; after a cancellation the first late
     * payment records a refund.
     */
    public PaymentOutcome confirmPayment(RequestId answered, MarketEstimator estimator, List<FlownSegment> supply,
                                         LocalDate gameDayNow, Instant now) {
        requireOwnRequest(answered);
        return switch (status) {
            case PENDING_PAYMENT -> {
                Preconditions.requireNonNull(estimator, INVALID, "estimator is required");
                Preconditions.requireNonNull(gameDayNow, INVALID, "gameDay is required");
                result = kind == StudyKind.AUDIT
                        ? StudyResult.Audit.of(terms, estimator.demandModel())
                        : new StudyResult.Simulation(estimator.estimate(terms, fares, supply == null ? List.of() : supply));
                gameDay = gameDayNow;
                status = StudyStatus.COMPLETED;
                completedAt = now;
                yield PaymentOutcome.SETTLED;
            }
            case CANCELLED -> {
                if (refundRequestId != null) {
                    yield PaymentOutcome.NO_CHANGE;
                }
                refundRequestId = RequestId.newId();
                registerEvent(new StudyRefundRequested(UUID.randomUUID(), now, id, playerId, refundRequestId, cost));
                yield PaymentOutcome.REFUND_REQUESTED;
            }
            case COMPLETED -> PaymentOutcome.NO_CHANGE;
        };
    }

    /** The wallet refused the fee: from {@code PENDING_PAYMENT} the study is cancelled; otherwise nothing changes. */
    public PaymentOutcome rejectPayment(RequestId answered, String reason, Instant now) {
        requireOwnRequest(answered);
        Preconditions.requireNonBlank(reason, INVALID, "A rejection reason is required");
        if (status != StudyStatus.PENDING_PAYMENT) {
            return PaymentOutcome.NO_CHANGE;
        }
        cancel(reason, now);
        return PaymentOutcome.REJECTED;
    }

    public boolean isPaymentOverdue(Instant now, Duration timeout) {
        return status == StudyStatus.PENDING_PAYMENT && !requestedAt.plus(timeout).isAfter(now);
    }

    /** Cancels with {@value #PAYMENT_TIMEOUT} if the payment is overdue; {@code true} if cancelled. */
    public boolean cancelIfPaymentOverdue(Instant now, Duration timeout) {
        if (!isPaymentOverdue(now, timeout)) {
            return false;
        }
        cancel(PAYMENT_TIMEOUT, now);
        return true;
    }

    public boolean awaitsPayment() {
        return status == StudyStatus.PENDING_PAYMENT;
    }

    /** Whole game days since the result was taken; empty until completed. */
    public Optional<Long> ageGameDays(LocalDate today) {
        return Optional.ofNullable(gameDay).map(d -> Math.max(0, today.toEpochDay() - d.toEpochDay()));
    }

    private void cancel(String reason, Instant now) {
        status = StudyStatus.CANCELLED;
        cancelReason = reason;
        cancelledAt = now;
    }

    private void requireOwnRequest(RequestId answered) {
        if (!Objects.equals(debitRequestId, answered)) {
            throw new InvariantViolationException(REQUEST_MISMATCH,
                    "Request " + answered + " is not the payment request of study " + id);
        }
    }

    public boolean isOwnedBy(PlayerId player) {
        return playerId.equals(player);
    }

    @Override
    public StudyId id() { return id; }
    public PlayerId playerId() { return playerId; }
    public StudyKind kind() { return kind; }
    public Optional<RouteId> routeId() { return Optional.ofNullable(routeId); }
    public Iata from() { return from; }
    public Iata to() { return to; }
    public MarketTerms terms() { return terms; }
    public Optional<Fares> fares() { return Optional.ofNullable(fares); }
    /** The fee debited (and refunded): the base fee less the research discount. */
    public long cost() { return cost; }
    /** The fee before the research discount. */
    public long baseCost() { return baseCost; }
    /** The research discount the fee got, in whole percent (0 when none). */
    public int discountPercent() { return discountPercent; }
    public RequestId debitRequestId() { return debitRequestId; }
    public StudyStatus status() { return status; }
    public Optional<String> cancelReason() { return Optional.ofNullable(cancelReason); }
    public Optional<RequestId> refundRequestId() { return Optional.ofNullable(refundRequestId); }
    public Instant requestedAt() { return requestedAt; }
    public Optional<Instant> completedAt() { return Optional.ofNullable(completedAt); }
    public Optional<Instant> cancelledAt() { return Optional.ofNullable(cancelledAt); }
    public Optional<LocalDate> gameDay() { return Optional.ofNullable(gameDay); }
    public Optional<StudyResult> result() { return Optional.ofNullable(result); }
}
