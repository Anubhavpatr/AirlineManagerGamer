package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.network.domain.event.RouteClosed;
import com.airlinemanager.network.domain.event.RouteOpened;
import com.airlinemanager.network.domain.event.RouteOpeningCancelled;
import com.airlinemanager.network.domain.event.RouteOpeningRequested;
import com.airlinemanager.network.domain.event.RoutePaymentRequested;
import com.airlinemanager.network.domain.event.RouteRefundRequested;
import com.airlinemanager.network.domain.exception.RouteNotActiveException;
import com.airlinemanager.network.domain.exception.SameAirportException;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A connection between two airports owned by a player. Opening it costs cash, paid through the
 * wallet (a choreographed saga, ADR 0008):
 *
 * <pre>
 * PENDING_PAYMENT ──confirmPayment──► ACTIVE ──close──► CLOSED
 *        ├──rejectPayment───────────► CANCELLED
 *        └──cancelIfPaymentOverdue──► CANCELLED
 * </pre>
 *
 * The airports are a snapshot ({@link AirportRef}) taken when the route was requested. A new route
 * starts at one of the player's hubs and is priced by {@link RoutePricing}: the gross cost minus the
 * hub's discount (ADR 0015). Routes requested before hubs existed have no hub ({@code hubId} null),
 * a gross cost equal to their cost and no discount. "At most one pending or active route per player
 * and airport pair" and "how many routes the hub has opened" span routes, so the application guards
 * them (locks + checks); this class guards everything about one route.
 */
public final class Route extends AggregateRoot<RouteId> {

    public static final String REQUEST_MISMATCH = "network.request_mismatch";
    private static final String INVALID = "network.invalid_route";

    private final RouteId id;
    private final PlayerId playerId;
    private final HubId hubId;
    private final AirportRef origin;
    private final AirportRef destination;
    private final long distanceKm;
    private final Money openingCost;
    private final Money grossCost;
    private final int discountPercent;
    private final RouteMarketSizes marketSizes;
    private final RequestId debitRequestId;
    private final Instant requestedAt;
    private RouteStatus status;
    private CancelReason cancelReason;
    private RequestId refundRequestId;
    private Instant openedAt;
    private Instant cancelledAt;
    private Instant closedAt;

    private Route(RouteId id, PlayerId playerId, HubId hubId, AirportRef origin, AirportRef destination,
                  long distanceKm, Money openingCost, Money grossCost, int discountPercent,
                  RouteMarketSizes marketSizes, RequestId debitRequestId, RouteStatus status, CancelReason cancelReason,
                  RequestId refundRequestId, Instant requestedAt, Instant openedAt, Instant cancelledAt,
                  Instant closedAt) {
        this.id = Preconditions.requireNonNull(id, INVALID, "id is required");
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.hubId = hubId;
        this.origin = Preconditions.requireNonNull(origin, INVALID, "origin is required");
        this.destination = Preconditions.requireNonNull(destination, INVALID, "destination is required");
        requireDifferent(origin.iata(), destination.iata());
        Preconditions.require(distanceKm >= 0, INVALID, "distanceKm must not be negative");
        this.distanceKm = distanceKm;
        this.openingCost = Preconditions.requireNonNull(openingCost, INVALID, "openingCost is required");
        Preconditions.require(openingCost.currency() == Currency.CASH, INVALID, "A route is paid in CASH");
        this.grossCost = Preconditions.requireNonNull(grossCost, INVALID, "grossCost is required");
        Preconditions.require(grossCost.currency() == Currency.CASH, INVALID, "A route is paid in CASH");
        Preconditions.require(openingCost.amount() <= grossCost.amount(), INVALID,
                "The cost must not exceed the gross cost");
        Preconditions.require(discountPercent >= 0 && discountPercent <= 100, INVALID, "Discount must be 0..100");
        this.discountPercent = discountPercent;
        this.marketSizes = marketSizes == null ? RouteMarketSizes.UNKNOWN : marketSizes;
        this.debitRequestId = Preconditions.requireNonNull(debitRequestId, INVALID, "debitRequestId is required");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        this.requestedAt = Preconditions.requireNonNull(requestedAt, INVALID, "requestedAt is required");
        Preconditions.require((status == RouteStatus.CANCELLED) == (cancelReason != null), INVALID,
                "Exactly the cancelled routes have a cancel reason");
        Preconditions.require(refundRequestId == null || status == RouteStatus.CANCELLED, INVALID,
                "Only a cancelled route can have a refund");
        this.cancelReason = cancelReason;
        this.refundRequestId = refundRequestId;
        this.openedAt = openedAt;
        this.cancelledAt = cancelledAt;
        this.closedAt = closedAt;
    }

    /**
     * Requests a new route from hub {@code hubId} (at {@code origin}), waiting for payment, and records
     * {@link RouteOpeningRequested} and {@link RoutePaymentRequested} (the debit request sent to the
     * wallet). The cost is the quote for the {@code routesOpenedAtHub + 1}-th route of the hub.
     * {@code marketSizes} are the two airports' sizes as World gave them (ADR 0023); kept for
     * {@link RouteOpened}, each may be {@code null}.
     *
     * @throws SameAirportException if origin and destination are the same airport
     * @throws com.airlinemanager.network.domain.exception.TooCloseException under the minimum distance
     */
    public static Route request(RouteId id, PlayerId playerId, HubId hubId, AirportRef origin,
                                AirportRef destination, RoutePricing pricing, int routesOpenedAtHub,
                                RequestId debitRequestId, Instant now, RouteMarketSizes marketSizes) {
        Preconditions.requireNonNull(hubId, INVALID, "A new route starts at a hub");
        Preconditions.requireNonNull(origin, INVALID, "origin is required");
        Preconditions.requireNonNull(destination, INVALID, "destination is required");
        Preconditions.requireNonNull(pricing, INVALID, "pricing is required");
        requireDifferent(origin.iata(), destination.iata());
        long distanceKm = origin.location().distanceKmTo(destination.location());
        pricing.requireFarEnough(origin.iata(), destination.iata(), distanceKm);
        RouteQuote quote = pricing.quote(distanceKm, routesOpenedAtHub);
        Money cost = quote.price();
        Route route = new Route(id, playerId, hubId, origin, destination, distanceKm, cost, quote.grossPrice(),
                quote.discountPercent(), marketSizes, debitRequestId, RouteStatus.PENDING_PAYMENT, null, null, now, null, null,
                null);
        route.registerEvent(new RouteOpeningRequested(UUID.randomUUID(), now, id, playerId, hubId, origin.iata(),
                destination.iata(), cost, quote.grossPrice(), quote.discountPercent(), debitRequestId));
        route.registerEvent(new RoutePaymentRequested(UUID.randomUUID(), now, id, playerId, debitRequestId, cost));
        return route;
    }

    /**
     * Rehydrates from persistence. Records no events. {@code hubId} is {@code null} for routes from
     * before hubs; {@code marketSizes} are unknown for routes from before round 7.
     */
    public static Route restore(RouteId id, PlayerId playerId, HubId hubId, AirportRef origin, AirportRef destination,
                                long distanceKm, Money openingCost, Money grossCost, int discountPercent,
                                RequestId debitRequestId, RouteStatus status, CancelReason cancelReason,
                                RequestId refundRequestId, Instant requestedAt, Instant openedAt,
                                Instant cancelledAt, Instant closedAt, RouteMarketSizes marketSizes) {
        return new Route(id, playerId, hubId, origin, destination, distanceKm, openingCost, grossCost,
                discountPercent, marketSizes, debitRequestId, status, cancelReason, refundRequestId, requestedAt, openedAt,
                cancelledAt, closedAt);
    }

    /** @throws SameAirportException if {@code a} and {@code b} are the same airport */
    public static void requireDifferent(Iata a, Iata b) {
        Preconditions.requireNonNull(a, Iata.INVALID, "IATA code is required");
        Preconditions.requireNonNull(b, Iata.INVALID, "IATA code is required");
        if (a.equals(b)) {
            throw new SameAirportException(a);
        }
    }

    /**
     * The wallet took the opening cost for {@code requestId}.
     * <ul>
     *   <li>{@code PENDING_PAYMENT}: becomes {@code ACTIVE}, records {@link RouteOpened}.</li>
     *   <li>{@code ACTIVE} or {@code CLOSED}: a repeated answer, nothing changes.</li>
     *   <li>{@code CANCELLED}: a late payment. The route stays cancelled and, the first time,
     *       records {@link RouteRefundRequested} under a new request id; afterwards nothing changes.</li>
     * </ul>
     *
     * @throws InvariantViolationException {@value #REQUEST_MISMATCH} if {@code requestId} is not this route's
     */
    public PaymentOutcome confirmPayment(RequestId requestId, Instant now) {
        requireOwnRequest(requestId);
        return switch (status) {
            case PENDING_PAYMENT -> {
                status = RouteStatus.ACTIVE;
                openedAt = now;
                registerEvent(new RouteOpened(UUID.randomUUID(), now, id, playerId, hubId, origin, destination,
                        distanceKm, marketSizes));
                yield PaymentOutcome.OPENED;
            }
            case CANCELLED -> {
                if (refundRequestId != null) {
                    yield PaymentOutcome.NO_CHANGE;
                }
                refundRequestId = RequestId.newId();
                registerEvent(new RouteRefundRequested(UUID.randomUUID(), now, id, playerId, refundRequestId,
                        openingCost));
                yield PaymentOutcome.REFUND_REQUESTED;
            }
            case ACTIVE, CLOSED -> PaymentOutcome.NO_CHANGE;
        };
    }

    /**
     * The wallet refused the debit for {@code requestId} ({@code reason} = its rejection code).
     * From {@code PENDING_PAYMENT} the route is cancelled and {@link RouteOpeningCancelled} recorded;
     * in any other state nothing changes (a repeat, or an answer that no longer matters).
     *
     * @throws InvariantViolationException {@value #REQUEST_MISMATCH} if {@code requestId} is not this route's
     */
    public PaymentOutcome rejectPayment(RequestId requestId, CancelReason reason, Instant now) {
        requireOwnRequest(requestId);
        Preconditions.requireNonNull(reason, CancelReason.INVALID, "Cancel reason is required");
        if (status != RouteStatus.PENDING_PAYMENT) {
            return PaymentOutcome.NO_CHANGE;
        }
        cancel(reason, now);
        return PaymentOutcome.CANCELLED;
    }

    /** {@code true} if the route still waits for payment and was requested at least {@code timeout} ago. */
    public boolean isPaymentOverdue(Instant now, Duration timeout) {
        return status == RouteStatus.PENDING_PAYMENT && !requestedAt.plus(timeout).isAfter(now);
    }

    /**
     * Cancels the route with {@link CancelReason#PAYMENT_TIMEOUT} if its payment is overdue (no answer
     * from the wallet, e.g. the debit request was dead-lettered).
     *
     * @return {@code true} if the route was cancelled; {@code false} if nothing changed
     */
    public boolean cancelIfPaymentOverdue(Instant now, Duration timeout) {
        if (!isPaymentOverdue(now, timeout)) {
            return false;
        }
        cancel(CancelReason.TIMEOUT, now);
        return true;
    }

    /**
     * Closes an active route and records {@link RouteClosed}. No refund (ADR 0008).
     *
     * @throws RouteNotActiveException if the route is not {@code ACTIVE}
     */
    public void close(Instant now) {
        if (status != RouteStatus.ACTIVE) {
            throw new RouteNotActiveException(id, status);
        }
        status = RouteStatus.CLOSED;
        closedAt = now;
        registerEvent(new RouteClosed(UUID.randomUUID(), now, id, playerId));
    }

    private void cancel(CancelReason reason, Instant now) {
        status = RouteStatus.CANCELLED;
        cancelReason = reason;
        cancelledAt = now;
        registerEvent(new RouteOpeningCancelled(UUID.randomUUID(), now, id, playerId, reason));
    }

    private void requireOwnRequest(RequestId requestId) {
        if (!Objects.equals(debitRequestId, requestId)) {
            throw new InvariantViolationException(REQUEST_MISMATCH,
                    "Request " + requestId + " is not the payment request of route " + id);
        }
    }

    public boolean isOwnedBy(PlayerId player) {
        return playerId.equals(player);
    }

    public AirportPair pair() {
        return AirportPair.of(origin.iata(), destination.iata());
    }

    @Override
    public RouteId id() { return id; }
    public PlayerId playerId() { return playerId; }
    /** Empty for a route requested before routes started at hubs (ADR 0015). */
    public Optional<HubId> hubId() { return Optional.ofNullable(hubId); }
    public AirportRef origin() { return origin; }
    public AirportRef destination() { return destination; }
    public long distanceKm() { return distanceKm; }
    public Money openingCost() { return openingCost; }
    public Money grossCost() { return grossCost; }
    public int discountPercent() { return discountPercent; }
    /** The airports' market sizes when the route was requested (ADR 0023); unknown parts are {@code null}. */
    public RouteMarketSizes marketSizes() { return marketSizes; }
    public RequestId debitRequestId() { return debitRequestId; }
    public RouteStatus status() { return status; }
    public Optional<CancelReason> cancelReason() { return Optional.ofNullable(cancelReason); }
    public Optional<RequestId> refundRequestId() { return Optional.ofNullable(refundRequestId); }
    public Instant requestedAt() { return requestedAt; }
    public Optional<Instant> openedAt() { return Optional.ofNullable(openedAt); }
    public Optional<Instant> cancelledAt() { return Optional.ofNullable(cancelledAt); }
    public Optional<Instant> closedAt() { return Optional.ofNullable(closedAt); }
}
