package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.network.domain.event.HubOpened;
import com.airlinemanager.network.domain.event.HubPaymentRequested;
import com.airlinemanager.network.domain.event.HubPurchaseCancelled;
import com.airlinemanager.network.domain.event.HubRefundRequested;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * An airport a player owns; every new route starts at one (ADR 0015). The first hub is free and
 * {@code ACTIVE} at once; later hubs are paid through the wallet, like a route (ADR 0008):
 *
 * <pre>
 * openFree ─────────────────────────────────► ACTIVE
 * requestPurchase ─► PENDING_PAYMENT ──confirmPayment──► ACTIVE
 *                          ├──rejectPayment──────────► CANCELLED
 *                          └──cancelIfPaymentOverdue─► CANCELLED
 * </pre>
 *
 * The airport is a snapshot ({@link AirportProfile}) taken when the hub was bought. "One hub per
 * player and airport", "the first hub is free" and the price (which depends on the player's other
 * hubs) span hubs, so the application guards them (lock + check); this class guards one hub.
 */
public final class Hub extends AggregateRoot<HubId> {

    public static final String REQUEST_MISMATCH = "network.request_mismatch";
    private static final String INVALID = "network.invalid_hub";

    private final HubId id;
    private final PlayerId playerId;
    private final AirportProfile airport;
    private final Money price;
    private final boolean free;
    private final RequestId debitRequestId;
    private final Instant requestedAt;
    private HubStatus status;
    private CancelReason cancelReason;
    private RequestId refundRequestId;
    private Instant activeAt;
    private Instant cancelledAt;

    private Hub(HubId id, PlayerId playerId, AirportProfile airport, Money price, boolean free,
                RequestId debitRequestId, HubStatus status, CancelReason cancelReason, RequestId refundRequestId,
                Instant requestedAt, Instant activeAt, Instant cancelledAt) {
        this.id = Preconditions.requireNonNull(id, INVALID, "id is required");
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.airport = Preconditions.requireNonNull(airport, INVALID, "airport is required");
        this.price = Preconditions.requireNonNull(price, INVALID, "price is required");
        Preconditions.require(price.currency() == Currency.CASH, INVALID, "A hub is paid in CASH");
        Preconditions.require(free == (price.amount() == 0), INVALID, "Exactly the free hubs cost nothing");
        Preconditions.require(free == (debitRequestId == null), INVALID, "Exactly the paid hubs have a debit request");
        this.free = free;
        this.debitRequestId = debitRequestId;
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        Preconditions.require(!free || status == HubStatus.ACTIVE, INVALID, "A free hub is active");
        this.requestedAt = Preconditions.requireNonNull(requestedAt, INVALID, "requestedAt is required");
        Preconditions.require((status == HubStatus.CANCELLED) == (cancelReason != null), INVALID,
                "Exactly the cancelled hubs have a cancel reason");
        Preconditions.require(refundRequestId == null || status == HubStatus.CANCELLED, INVALID,
                "Only a cancelled hub can have a refund");
        this.cancelReason = cancelReason;
        this.refundRequestId = refundRequestId;
        this.activeAt = activeAt;
        this.cancelledAt = cancelledAt;
    }

    /** The player's first hub: free, {@code ACTIVE} at once, records {@link HubOpened}. No wallet request. */
    public static Hub openFree(HubId id, PlayerId playerId, AirportProfile airport, Instant now) {
        Hub hub = new Hub(id, playerId, airport, Money.cash(0), true, null, HubStatus.ACTIVE, null, null, now, now,
                null);
        hub.registerOpened(now);
        return hub;
    }

    /**
     * A paid hub, waiting for payment of {@code price}; records {@link HubPaymentRequested} (the debit
     * request sent to the wallet, reason {@code hub.purchase}).
     */
    public static Hub requestPurchase(HubId id, PlayerId playerId, AirportProfile airport, Money price,
                                      RequestId debitRequestId, Instant now) {
        Preconditions.requireNonNull(price, INVALID, "price is required");
        Preconditions.require(price.amount() > 0, INVALID, "A paid hub costs more than nothing");
        Preconditions.requireNonNull(debitRequestId, INVALID, "debitRequestId is required");
        Hub hub = new Hub(id, playerId, airport, price, false, debitRequestId, HubStatus.PENDING_PAYMENT, null, null,
                now, null, null);
        hub.registerEvent(new HubPaymentRequested(UUID.randomUUID(), now, id, playerId, debitRequestId, price));
        return hub;
    }

    /** Rehydrates from persistence. Records no events. */
    public static Hub restore(HubId id, PlayerId playerId, AirportProfile airport, Money price, boolean free,
                              RequestId debitRequestId, HubStatus status, CancelReason cancelReason,
                              RequestId refundRequestId, Instant requestedAt, Instant activeAt, Instant cancelledAt) {
        return new Hub(id, playerId, airport, price, free, debitRequestId, status, cancelReason, refundRequestId,
                requestedAt, activeAt, cancelledAt);
    }

    /**
     * The wallet took the price for {@code requestId}: {@code PENDING_PAYMENT → ACTIVE} with
     * {@link HubOpened}; a repeat changes nothing; after a cancellation the first late payment records
     * {@link HubRefundRequested} under a new request id.
     *
     * @throws InvariantViolationException {@value #REQUEST_MISMATCH} if {@code requestId} is not this hub's
     */
    public PaymentOutcome confirmPayment(RequestId requestId, Instant now) {
        requireOwnRequest(requestId);
        return switch (status) {
            case PENDING_PAYMENT -> {
                status = HubStatus.ACTIVE;
                activeAt = now;
                registerOpened(now);
                yield PaymentOutcome.OPENED;
            }
            case CANCELLED -> {
                if (refundRequestId != null) {
                    yield PaymentOutcome.NO_CHANGE;
                }
                refundRequestId = RequestId.newId();
                registerEvent(new HubRefundRequested(UUID.randomUUID(), now, id, playerId, refundRequestId, price));
                yield PaymentOutcome.REFUND_REQUESTED;
            }
            case ACTIVE -> PaymentOutcome.NO_CHANGE;
        };
    }

    /**
     * The wallet refused the debit: from {@code PENDING_PAYMENT} the purchase is cancelled with
     * {@link HubPurchaseCancelled}; otherwise nothing changes.
     *
     * @throws InvariantViolationException {@value #REQUEST_MISMATCH} if {@code requestId} is not this hub's
     */
    public PaymentOutcome rejectPayment(RequestId requestId, CancelReason reason, Instant now) {
        requireOwnRequest(requestId);
        Preconditions.requireNonNull(reason, CancelReason.INVALID, "Cancel reason is required");
        if (status != HubStatus.PENDING_PAYMENT) {
            return PaymentOutcome.NO_CHANGE;
        }
        cancel(reason, now);
        return PaymentOutcome.CANCELLED;
    }

    public boolean isPaymentOverdue(Instant now, Duration timeout) {
        return status == HubStatus.PENDING_PAYMENT && !requestedAt.plus(timeout).isAfter(now);
    }

    /** Cancels with {@link CancelReason#PAYMENT_TIMEOUT} if the payment is overdue; {@code true} if cancelled. */
    public boolean cancelIfPaymentOverdue(Instant now, Duration timeout) {
        if (!isPaymentOverdue(now, timeout)) {
            return false;
        }
        cancel(CancelReason.TIMEOUT, now);
        return true;
    }

    private void cancel(CancelReason reason, Instant now) {
        status = HubStatus.CANCELLED;
        cancelReason = reason;
        cancelledAt = now;
        registerEvent(new HubPurchaseCancelled(UUID.randomUUID(), now, id, playerId, airport.iata(), reason));
    }

    private void registerOpened(Instant now) {
        registerEvent(new HubOpened(UUID.randomUUID(), now, id, playerId, airport.ref(),
                airport.market().runwayCategory(), free, price));
    }

    private void requireOwnRequest(RequestId requestId) {
        if (free || !Objects.equals(debitRequestId, requestId)) {
            throw new InvariantViolationException(REQUEST_MISMATCH,
                    "Request " + requestId + " is not the payment request of hub " + id);
        }
    }

    public boolean isOwnedBy(PlayerId player) {
        return playerId.equals(player);
    }

    /** {@code true} if routes and audits may start here. */
    public boolean isActive() {
        return status == HubStatus.ACTIVE;
    }

    @Override
    public HubId id() { return id; }
    public PlayerId playerId() { return playerId; }
    public AirportProfile airport() { return airport; }
    public Iata iata() { return airport.iata(); }
    public Money price() { return price; }
    public boolean free() { return free; }
    public Optional<RequestId> debitRequestId() { return Optional.ofNullable(debitRequestId); }
    public HubStatus status() { return status; }
    public Optional<CancelReason> cancelReason() { return Optional.ofNullable(cancelReason); }
    public Optional<RequestId> refundRequestId() { return Optional.ofNullable(refundRequestId); }
    public Instant requestedAt() { return requestedAt; }
    public Optional<Instant> activeAt() { return Optional.ofNullable(activeAt); }
    public Optional<Instant> cancelledAt() { return Optional.ofNullable(cancelledAt); }
}
