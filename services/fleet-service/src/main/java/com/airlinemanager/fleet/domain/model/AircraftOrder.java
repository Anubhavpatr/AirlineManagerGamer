package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.fleet.domain.event.AircraftOrderPaymentRequested;
import com.airlinemanager.fleet.domain.event.AircraftOrderRefundRequested;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * An order of 1 to 10 aircraft of one model and one cabin layout at a discounted unit price, paid with
 * one wallet debit for the total (round 11 brief F-b, ADR 0039):
 *
 * <pre>
 * PAYMENT_PENDING ──paid──► PAID ──one aircraft per fulfilment step──► COMPLETED (created = quantity)
 *        ├──rejected──────► REJECTED
 *        └──timeout───────► TIMED_OUT ──late debit──► refund requested once
 * </pre>
 *
 * The aircraft of an order have deterministic ids, v5 {@code order:<orderId>:<n>} for {@code n = 1..quantity},
 * so a step repeated after a crash cannot create a second aircraft (the aircraft primary key is the backstop).
 */
public final class AircraftOrder extends AggregateRoot<AircraftOrderId> {

    public static final String INVALID = "fleet.invalid_order";

    private final AircraftOrderId id;
    private final PlayerId playerId;
    private final AircraftModelId modelId;
    private final CabinLayout cabin;
    private final int quantity;
    private final Money unitPrice;
    private final int discountBp;
    private final Money total;
    private final RequestId requestId;
    private final Instant requestedAt;
    private OrderStatus status;
    private int created;
    private Instant resolvedAt;
    private RequestId refundRequestId;

    private AircraftOrder(AircraftOrderId id, PlayerId playerId, AircraftModelId modelId, CabinLayout cabin,
                          int quantity, Money unitPrice, int discountBp, Money total, RequestId requestId,
                          OrderStatus status, int created, Instant requestedAt, Instant resolvedAt,
                          RequestId refundRequestId) {
        this.id = Preconditions.requireNonNull(id, INVALID, "id is required");
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.modelId = Preconditions.requireNonNull(modelId, INVALID, "modelId is required");
        this.cabin = Preconditions.requireNonNull(cabin, INVALID, "cabin is required");
        this.unitPrice = Preconditions.requireNonNull(unitPrice, INVALID, "unitPrice is required");
        this.total = Preconditions.requireNonNull(total, INVALID, "total is required");
        this.requestId = Preconditions.requireNonNull(requestId, INVALID, "requestId is required");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        this.requestedAt = Preconditions.requireNonNull(requestedAt, INVALID, "requestedAt is required");
        PurchaseDiscount.requireQuantity(quantity);
        Preconditions.require(unitPrice.currency() == Currency.CASH && unitPrice.amount() > 0, INVALID,
                "The unit price is a positive CASH amount");
        Preconditions.require(discountBp >= 0 && discountBp < PurchaseDiscount.FULL_BP, INVALID,
                "The discount is 0 to 9,999 bp");
        Preconditions.require(total.currency() == Currency.CASH
                && total.amount() == Math.multiplyExact(quantity, unitPrice.amount()), INVALID,
                "total = quantity × unitPrice");
        Preconditions.require(created >= 0 && created <= quantity, INVALID, "created is 0 to quantity");
        Preconditions.require(created == 0 || status == OrderStatus.PAID || status == OrderStatus.COMPLETED, INVALID,
                "Only a paid order has aircraft");
        Preconditions.require(status != OrderStatus.COMPLETED || created == quantity, INVALID,
                "A completed order has all its aircraft");
        Preconditions.require((status == OrderStatus.PAYMENT_PENDING) == (resolvedAt == null), INVALID,
                "Exactly the answered orders have resolvedAt");
        Preconditions.require(refundRequestId == null || status == OrderStatus.TIMED_OUT, INVALID,
                "Only a timed-out order can be refunded");
        this.quantity = quantity;
        this.discountBp = discountBp;
        this.created = created;
        this.resolvedAt = resolvedAt;
        this.refundRequestId = refundRequestId;
    }

    /**
     * Places an order of {@code quantity} aircraft of {@code model} with {@code cabin}, priced by
     * {@link OrderQuote} under {@code capBp}. Records {@link AircraftOrderPaymentRequested} (the one debit
     * for the total).
     *
     * @throws com.airlinemanager.fleet.domain.exception.InvalidQuantityException outside 1..10
     * @throws com.airlinemanager.fleet.domain.exception.InvalidCabinException    the cabin does not fit the model
     */
    public static AircraftOrder place(AircraftOrderId id, PlayerId playerId, AircraftModel model, CabinLayout cabin,
                                      int quantity, int capBp, RequestId requestId, Instant now) {
        Preconditions.requireNonNull(model, INVALID, "model is required");
        Preconditions.requireNonNull(cabin, INVALID, "cabin is required");
        OrderQuote quote = OrderQuote.of(model, quantity, capBp);
        cabin.requireFits(model.snapshot());
        AircraftOrder order = new AircraftOrder(id, playerId, model.id(), cabin, quantity,
                Money.cash(quote.unitPrice()), quote.discountBp(), Money.cash(quote.total()), requestId,
                OrderStatus.PAYMENT_PENDING, 0, now, null, null);
        order.registerEvent(new AircraftOrderPaymentRequested(UUID.randomUUID(), now, id, playerId, requestId,
                order.total));
        return order;
    }

    /** Rehydrates from persistence. Records no events. */
    public static AircraftOrder restore(AircraftOrderId id, PlayerId playerId, AircraftModelId modelId,
                                        CabinLayout cabin, int quantity, Money unitPrice, int discountBp, Money total,
                                        RequestId requestId, OrderStatus status, int created, Instant requestedAt,
                                        Instant resolvedAt, RequestId refundRequestId) {
        return new AircraftOrder(id, playerId, modelId, cabin, quantity, unitPrice, discountBp, total, requestId,
                status, created, requestedAt, resolvedAt, refundRequestId);
    }

    // --- payment -----------------------------------------------------------------------------------

    /**
     * The wallet took the total. Pending: {@code PAID} (the fulfilment job creates the aircraft). Timed out,
     * the first time: {@link AircraftOrderRefundRequested} (refund id v5 {@code order:<orderId>:refund}).
     * Anything else is a repeat.
     *
     * @throws InvariantViolationException {@value Aircraft#REQUEST_MISMATCH} for another request id
     */
    public OrderPaymentOutcome confirmPayment(RequestId answered, Instant now) {
        requireOwnRequest(answered);
        if (status == OrderStatus.PAYMENT_PENDING) {
            status = OrderStatus.PAID;
            resolvedAt = now;
            return OrderPaymentOutcome.PAID;
        }
        if (status == OrderStatus.TIMED_OUT && refundRequestId == null) {
            refundRequestId = new RequestId(NameBasedUuid.v5("order:" + id + ":refund"));
            registerEvent(new AircraftOrderRefundRequested(UUID.randomUUID(), now, id, playerId, refundRequestId,
                    total, requestId));
            return OrderPaymentOutcome.REFUND_REQUESTED;
        }
        return OrderPaymentOutcome.NO_CHANGE;
    }

    /** The wallet refused the debit: a pending order is {@code REJECTED}; otherwise nothing changes. */
    public OrderPaymentOutcome rejectPayment(RequestId answered, Instant now) {
        requireOwnRequest(answered);
        if (status != OrderStatus.PAYMENT_PENDING) {
            return OrderPaymentOutcome.NO_CHANGE;
        }
        status = OrderStatus.REJECTED;
        resolvedAt = now;
        return OrderPaymentOutcome.REJECTED;
    }

    /** {@code true} if the debit still waits for an answer after {@code timeout}. */
    public boolean isPaymentOverdue(Instant now, Duration timeout) {
        return status == OrderStatus.PAYMENT_PENDING && !requestedAt.plus(timeout).isAfter(now);
    }

    /**
     * The payment timeout job's step: {@code TIMED_OUT} if the debit is still unanswered after {@code timeout}
     * (domain re-check of the claim).
     *
     * @return {@code true} if the order timed out now
     */
    public boolean expireOverduePayment(Instant now, Duration timeout) {
        if (!isPaymentOverdue(now, timeout)) {
            return false;
        }
        status = OrderStatus.TIMED_OUT;
        resolvedAt = now;
        return true;
    }

    // --- fulfilment ----------------------------------------------------------------------------------

    /** Paid and not every aircraft exists yet: the fulfilment job's domain re-check. */
    public boolean hasAircraftToCreate() {
        return status == OrderStatus.PAID && created < quantity;
    }

    /** The id of the next aircraft to create, v5 {@code order:<orderId>:<created + 1>}. */
    public AircraftId nextAircraftId() {
        Preconditions.require(hasAircraftToCreate(), INVALID, "The order has no aircraft left to create");
        return aircraftId(created + 1);
    }

    /** The money request id of the next aircraft's (already settled) purchase, v5 {@code order:<orderId>:<n>:purchase}. */
    public RequestId nextPurchaseRequestId() {
        Preconditions.require(hasAircraftToCreate(), INVALID, "The order has no aircraft left to create");
        return new RequestId(NameBasedUuid.v5("order:" + id + ":" + (created + 1) + ":purchase"));
    }

    /**
     * Counts the aircraft {@code aircraftId} (the one {@link #nextAircraftId()} gave) as created;
     * {@code COMPLETED} once {@code created = quantity}.
     *
     * @return {@code true} if the order is now completed
     */
    public boolean recordAircraftCreated(AircraftId aircraftId) {
        Preconditions.require(hasAircraftToCreate(), INVALID, "The order has no aircraft left to create");
        Preconditions.require(aircraftId(created + 1).equals(aircraftId), INVALID,
                "Aircraft " + aircraftId + " is not the next aircraft of order " + id);
        created++;
        if (created == quantity) {
            status = OrderStatus.COMPLETED;
            return true;
        }
        return false;
    }

    /** The ids of the aircraft created so far, in order. */
    public List<AircraftId> aircraftIds() {
        List<AircraftId> ids = new ArrayList<>(created);
        for (int n = 1; n <= created; n++) {
            ids.add(aircraftId(n));
        }
        return List.copyOf(ids);
    }

    private AircraftId aircraftId(int n) {
        return new AircraftId(NameBasedUuid.v5("order:" + id + ":" + n));
    }

    private void requireOwnRequest(RequestId answered) {
        if (!requestId.equals(answered)) {
            throw new InvariantViolationException(Aircraft.REQUEST_MISMATCH,
                    "Request " + answered + " is not the payment of order " + id);
        }
    }

    // --- reads ---------------------------------------------------------------------------------------

    @Override
    public AircraftOrderId id() {
        return id;
    }

    public PlayerId playerId() {
        return playerId;
    }

    public boolean isOwnedBy(PlayerId player) {
        return playerId.equals(player);
    }

    public AircraftModelId modelId() {
        return modelId;
    }

    public CabinLayout cabin() {
        return cabin;
    }

    public int quantity() {
        return quantity;
    }

    public Money unitPrice() {
        return unitPrice;
    }

    public int discountBp() {
        return discountBp;
    }

    public Money total() {
        return total;
    }

    public RequestId requestId() {
        return requestId;
    }

    public OrderStatus status() {
        return status;
    }

    public int created() {
        return created;
    }

    public Instant requestedAt() {
        return requestedAt;
    }

    public Optional<Instant> resolvedAt() {
        return Optional.ofNullable(resolvedAt);
    }

    public Optional<RequestId> refundRequestId() {
        return Optional.ofNullable(refundRequestId);
    }
}
