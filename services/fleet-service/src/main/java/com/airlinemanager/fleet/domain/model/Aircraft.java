package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.fleet.domain.event.AircraftAssigned;
import com.airlinemanager.fleet.domain.event.AircraftDelivered;
import com.airlinemanager.fleet.domain.event.AircraftDeliveryScheduled;
import com.airlinemanager.fleet.domain.event.AircraftOrderCancelled;
import com.airlinemanager.fleet.domain.event.AircraftOrdered;
import com.airlinemanager.fleet.domain.event.AircraftPaymentRequested;
import com.airlinemanager.fleet.domain.event.AircraftRefundRequested;
import com.airlinemanager.fleet.domain.event.AircraftSaleCreditRequested;
import com.airlinemanager.fleet.domain.event.AircraftSold;
import com.airlinemanager.fleet.domain.event.AircraftUnassigned;
import com.airlinemanager.fleet.domain.event.CabinConfigured;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckCompleted;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckRejected;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckRequested;
import com.airlinemanager.fleet.domain.exception.AircraftAssignedException;
import com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException;
import com.airlinemanager.fleet.domain.exception.AircraftWornOutException;
import com.airlinemanager.fleet.domain.exception.CheckNotNeededException;
import com.airlinemanager.fleet.domain.exception.PaymentPendingException;
import com.airlinemanager.fleet.domain.exception.RouteNotActiveException;
import com.airlinemanager.fleet.domain.exception.SaleValueChangedException;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * One plane owned by a player (ADR 0011). Bought through a choreographed saga with the wallet, then
 * delivered after a real-time delay and possibly sold (ADR 0020):
 *
 * <pre>
 * PENDING_PAYMENT ──purchase paid──► IN_DELIVERY ──delivery due──► IN_SERVICE ──sold──► SOLD
 *        ├──purchase rejected──────► CANCELLED
 *        └──payment timeout────────► CANCELLED
 * </pre>
 *
 * Every debit asked of the wallet (purchase, checks) is a {@link MoneyRequest}; at most one is
 * pending at a time. Wear and age are derived from game time ({@link WearState}); the aircraft
 * itself never ticks. "Unique registration per player" spans aircraft, so the application guards it.
 */
public final class Aircraft extends AggregateRoot<AircraftId> {

    public static final String REQUEST_MISMATCH = "fleet.request_mismatch";
    private static final String INVALID = "fleet.invalid_aircraft";

    private final AircraftId id;
    private final PlayerId playerId;
    private final ModelSnapshot model;
    private final Registration registration;
    private final Money price;
    private final Instant orderedAt;
    private final List<MoneyRequest> requests;
    private CabinLayout cabin;
    private AircraftStatus status;
    private Assignment assignment;
    private WearState wear;
    private CancelReason cancelReason;
    private Instant deliveredAt;
    private Instant deliveryDueAt;
    private Instant soldAt;

    private Aircraft(AircraftId id, PlayerId playerId, ModelSnapshot model, Registration registration, Money price,
                     CabinLayout cabin, AircraftStatus status, Assignment assignment, WearState wear,
                     List<MoneyRequest> requests, CancelReason cancelReason, Instant orderedAt, Instant deliveredAt,
                     Instant deliveryDueAt, Instant soldAt) {
        this.id = Preconditions.requireNonNull(id, INVALID, "id is required");
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.model = Preconditions.requireNonNull(model, INVALID, "model is required");
        this.registration = Preconditions.requireNonNull(registration, INVALID, "registration is required");
        this.price = Preconditions.requireNonNull(price, INVALID, "price is required");
        this.cabin = Preconditions.requireNonNull(cabin, INVALID, "cabin is required");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        this.wear = Preconditions.requireNonNull(wear, INVALID, "wear is required");
        this.orderedAt = Preconditions.requireNonNull(orderedAt, INVALID, "orderedAt is required");
        Preconditions.requireNonNull(requests, INVALID, "requests are required");
        this.requests = new ArrayList<>(requests);
        Preconditions.require(this.requests.stream().filter(MoneyRequest::isPending).count() <= 1, INVALID,
                "At most one money request is pending");
        Preconditions.require(this.requests.stream().filter(r -> r.purpose() == RequestPurpose.PURCHASE).count() == 1,
                INVALID, "An aircraft has exactly one purchase request");
        Preconditions.require((status == AircraftStatus.CANCELLED) == (cancelReason != null), INVALID,
                "Exactly the cancelled aircraft have a cancel reason");
        Preconditions.require(assignment == null || status == AircraftStatus.IN_SERVICE, INVALID,
                "Only an aircraft in service can be assigned");
        Preconditions.require((status == AircraftStatus.IN_SERVICE || status == AircraftStatus.SOLD)
                == (deliveredAt != null), INVALID, "Exactly the aircraft in service or sold have been delivered");
        Preconditions.require((status == AircraftStatus.IN_DELIVERY) == (deliveryDueAt != null), INVALID,
                "Exactly the aircraft in delivery have a delivery due time");
        Preconditions.require((status == AircraftStatus.SOLD) == (soldAt != null), INVALID,
                "Exactly the sold aircraft have a sale time");
        Preconditions.require(this.requests.stream().filter(r -> r.purpose() == RequestPurpose.SALE).count()
                == (status == AircraftStatus.SOLD ? 1 : 0), INVALID, "Exactly the sold aircraft have one sale request");
        this.assignment = assignment;
        this.cancelReason = cancelReason;
        this.deliveredAt = deliveredAt;
        this.deliveryDueAt = deliveryDueAt;
        this.soldAt = soldAt;
    }

    /**
     * Orders a new aircraft of {@code model} with {@code cabin}, waiting for payment of the model's
     * price under {@code purchaseRequestId}. Records {@link AircraftOrdered} and
     * {@link AircraftPaymentRequested} (the debit request sent to the wallet).
     *
     * @throws com.airlinemanager.fleet.domain.exception.InvalidCabinException if the cabin does not fit the model
     */
    public static Aircraft order(AircraftId id, PlayerId playerId, AircraftModel model, CabinLayout cabin,
                                 Registration registration, RequestId purchaseRequestId, Instant now) {
        Preconditions.requireNonNull(model, INVALID, "model is required");
        Preconditions.requireNonNull(cabin, INVALID, "cabin is required");
        ModelSnapshot snapshot = model.snapshot();
        cabin.requireFits(snapshot);
        MoneyRequest purchase = MoneyRequest.pending(purchaseRequestId, RequestPurpose.PURCHASE, model.price(), now);
        Aircraft aircraft = new Aircraft(id, playerId, snapshot, registration, model.price(), cabin,
                AircraftStatus.PENDING_PAYMENT, null, WearState.newAt(now), List.of(purchase), null, now, null, null,
                null);
        aircraft.registerEvent(new AircraftOrdered(UUID.randomUUID(), now, id, playerId, snapshot.modelId(),
                model.price(), purchaseRequestId));
        aircraft.registerEvent(new AircraftPaymentRequested(UUID.randomUUID(), now, id, playerId, purchaseRequestId,
                model.price()));
        return aircraft;
    }

    /**
     * One aircraft of a paid multiple-aircraft order (ADR 0039): already paid, so it starts
     * {@code IN_DELIVERY} until {@code now} plus the delivery time of the model's category (the rule of
     * {@link #confirmPayment}). Its purchase is recorded as a settled {@link MoneyRequest} under
     * {@code purchaseRequestId} (derived per aircraft; the wallet never sees it) for {@code unitPrice}.
     * Records {@link AircraftOrdered} (price {@code unitPrice}, request id {@code orderRequestId}, the order's
     * debit) then {@link AircraftDeliveryScheduled}: consumers see the usual per-aircraft sequence.
     *
     * @throws com.airlinemanager.fleet.domain.exception.InvalidCabinException if the cabin does not fit the model
     */
    public static Aircraft fromPaidOrder(AircraftId id, PlayerId playerId, AircraftModel model, CabinLayout cabin,
                                         Registration registration, Money unitPrice, RequestId orderRequestId,
                                         RequestId purchaseRequestId, DeliveryTimes deliveryTimes, Instant now) {
        Preconditions.requireNonNull(model, INVALID, "model is required");
        Preconditions.requireNonNull(cabin, INVALID, "cabin is required");
        Preconditions.requireNonNull(orderRequestId, INVALID, "orderRequestId is required");
        Preconditions.requireNonNull(deliveryTimes, INVALID, "deliveryTimes are required");
        ModelSnapshot snapshot = model.snapshot();
        cabin.requireFits(snapshot);
        MoneyRequest purchase = MoneyRequest.settled(purchaseRequestId, RequestPurpose.PURCHASE, unitPrice, now);
        Instant dueAt = now.plus(deliveryTimes.durationFor(snapshot.category()));
        Aircraft aircraft = new Aircraft(id, playerId, snapshot, registration, unitPrice, cabin,
                AircraftStatus.IN_DELIVERY, null, WearState.newAt(now), List.of(purchase), null, now, null, dueAt,
                null);
        aircraft.registerEvent(new AircraftOrdered(UUID.randomUUID(), now, id, playerId, snapshot.modelId(),
                unitPrice, orderRequestId));
        aircraft.registerEvent(new AircraftDeliveryScheduled(UUID.randomUUID(), now, id, playerId,
                snapshot.modelId(), registration, dueAt));
        return aircraft;
    }

    /** Rehydrates from persistence. Records no events. For an aircraft that is neither in delivery nor sold. */
    public static Aircraft restore(AircraftId id, PlayerId playerId, ModelSnapshot model, Registration registration,
                                   Money price, CabinLayout cabin, AircraftStatus status, Assignment assignment,
                                   WearState wear, List<MoneyRequest> requests, CancelReason cancelReason,
                                   Instant orderedAt, Instant deliveredAt) {
        return restore(id, playerId, model, registration, price, cabin, status, assignment, wear, requests,
                cancelReason, orderedAt, deliveredAt, null, null);
    }

    /**
     * Rehydrates from persistence, with the delivery due time ({@code IN_DELIVERY} only) and the sale
     * time ({@code SOLD} only). Records no events.
     */
    public static Aircraft restore(AircraftId id, PlayerId playerId, ModelSnapshot model, Registration registration,
                                   Money price, CabinLayout cabin, AircraftStatus status, Assignment assignment,
                                   WearState wear, List<MoneyRequest> requests, CancelReason cancelReason,
                                   Instant orderedAt, Instant deliveredAt, Instant deliveryDueAt, Instant soldAt) {
        return new Aircraft(id, playerId, model, registration, price, cabin, status, assignment, wear, requests,
                cancelReason, orderedAt, deliveredAt, deliveryDueAt, soldAt);
    }

    // --- payments --------------------------------------------------------------------------------

    /**
     * The wallet took the money for {@code requestId}.
     * <ul>
     *   <li>Pending purchase: {@code IN_DELIVERY} until {@code now} plus the delivery time of the model's
     *       category, {@link AircraftDeliveryScheduled} (ADR 0020); {@link #deliver} completes it.</li>
     *   <li>Pending check: wear reset (Check D: age too), {@link MaintenanceCheckCompleted}.</li>
     *   <li>Expired request, the first time: {@link AircraftRefundRequested} under a new request id.</li>
     *   <li>Anything else: a repeat; nothing changes.</li>
     * </ul>
     *
     * @throws InvariantViolationException {@value #REQUEST_MISMATCH} if {@code requestId} is not one of this aircraft's
     */
    public PaymentOutcome confirmPayment(RequestId requestId, DeliveryTimes deliveryTimes, Instant now) {
        Preconditions.requireNonNull(deliveryTimes, INVALID, "deliveryTimes are required");
        MoneyRequest request = request(requestId);
        if (request.state() == RequestState.EXPIRED) {
            if (request.refundRequestId() != null) {
                return PaymentOutcome.NO_CHANGE;
            }
            RequestId refund = RequestId.newId();
            replace(request.refunded(refund));
            registerEvent(new AircraftRefundRequested(UUID.randomUUID(), now, id, playerId, refund, request.amount(),
                    requestId));
            return PaymentOutcome.REFUND_REQUESTED;
        }
        if (!request.isPending()) {
            return PaymentOutcome.NO_CHANGE;
        }
        replace(request.resolve(RequestState.PAID, now));
        if (request.purpose() == RequestPurpose.PURCHASE) {
            status = AircraftStatus.IN_DELIVERY;
            // Postgres keeps microseconds: the event must announce exactly the time that is stored and shown.
            deliveryDueAt = now.plus(deliveryTimes.durationFor(model.category())).truncatedTo(ChronoUnit.MICROS);
            registerEvent(new AircraftDeliveryScheduled(UUID.randomUUID(), now, id, playerId, model.modelId(),
                    registration, deliveryDueAt));
            return PaymentOutcome.DELIVERY_SCHEDULED;
        }
        CheckType check = request.purpose().check();
        wear = wear.afterCheck(check, now);
        registerEvent(new MaintenanceCheckCompleted(UUID.randomUUID(), now, id, playerId, check));
        return PaymentOutcome.CHECK_COMPLETED;
    }

    /**
     * The wallet refused the debit for {@code requestId} ({@code reason} = its rejection code). A
     * pending purchase cancels the order ({@link AircraftOrderCancelled}); a pending check is dropped
     * ({@link MaintenanceCheckRejected}). In any other state nothing changes.
     *
     * @throws InvariantViolationException {@value #REQUEST_MISMATCH} if {@code requestId} is not one of this aircraft's
     */
    public PaymentOutcome rejectPayment(RequestId requestId, CancelReason reason, Instant now) {
        Preconditions.requireNonNull(reason, CancelReason.INVALID, "Cancel reason is required");
        MoneyRequest request = request(requestId);
        if (!request.isPending()) {
            return PaymentOutcome.NO_CHANGE;
        }
        return fail(request, RequestState.REJECTED, reason, now);
    }

    /** {@code true} if a money request still waits for an answer after {@code timeout}. */
    public boolean hasOverduePayment(Instant now, Duration timeout) {
        return pendingRequest().filter(r -> r.isOverdue(now, timeout)).isPresent();
    }

    /**
     * Expires the pending money request if it got no answer within {@code timeout}, with reason
     * {@link CancelReason#PAYMENT_TIMEOUT}: a purchase is cancelled, a check dropped.
     *
     * @return {@code true} if something expired
     */
    public boolean expireOverduePayment(Instant now, Duration timeout) {
        Optional<MoneyRequest> overdue = pendingRequest().filter(r -> r.isOverdue(now, timeout));
        if (overdue.isEmpty()) {
            return false;
        }
        fail(overdue.get(), RequestState.EXPIRED, CancelReason.TIMEOUT, now);
        return true;
    }

    private PaymentOutcome fail(MoneyRequest request, RequestState newState, CancelReason reason, Instant now) {
        replace(request.resolve(newState, now));
        if (request.purpose() == RequestPurpose.PURCHASE) {
            status = AircraftStatus.CANCELLED;
            cancelReason = reason;
            registerEvent(new AircraftOrderCancelled(UUID.randomUUID(), now, id, playerId, reason));
            return PaymentOutcome.ORDER_CANCELLED;
        }
        registerEvent(new MaintenanceCheckRejected(UUID.randomUUID(), now, id, playerId, request.purpose().check(),
                reason));
        return PaymentOutcome.CHECK_REJECTED;
    }

    // --- delivery (ADR 0020) -----------------------------------------------------------------------

    /** {@code true} if the aircraft is in delivery and its delivery is due at {@code now}. */
    public boolean isDeliveryDue(Instant now) {
        return status == AircraftStatus.IN_DELIVERY && !now.isBefore(deliveryDueAt);
    }

    /**
     * The aircraft arrives: {@code IN_SERVICE}, and its wear and age clock starts at {@code now} (the
     * real delivery instant). Records {@link AircraftDelivered} (6a payload). The delivery job calls
     * this for every claimed row; the domain re-checks state and due time.
     *
     * @return {@code false} if the aircraft is not in delivery or not yet due (nothing changes)
     */
    public boolean deliver(Instant now) {
        Preconditions.requireNonNull(now, INVALID, "now is required");
        if (!isDeliveryDue(now)) {
            return false;
        }
        status = AircraftStatus.IN_SERVICE;
        deliveryDueAt = null;
        deliveredAt = now;
        wear = WearState.newAt(now);
        registerEvent(new AircraftDelivered(UUID.randomUUID(), now, id, playerId, model.modelId(), model.name(),
                registration, cabin));
        return true;
    }

    // --- sale (ADR 0020) ---------------------------------------------------------------------------

    /**
     * What the market pays for this aircraft at {@code now}: its purchase price (own snapshot) times
     * the age factor of its band and the wear term, never below the parts value ({@link SaleRules}).
     *
     * @throws AircraftNotInServiceException not in service
     */
    public SaleQuote saleValue(GameClock clock, Instant now) {
        requireInService("sell");
        return SaleRules.quote(price.amount(), ageBand(clock, now), wearPercent(clock, now));
    }

    /**
     * Sells the aircraft to the market if its value, computed now, is at least {@code minValue} (the
     * value the player accepted: a compare-and-set under the row lock). The aircraft becomes
     * {@code SOLD} and records the credit as a settled {@link MoneyRequest} ({@code SALE}). Records
     * {@link AircraftSold} and {@link AircraftSaleCreditRequested} (sent as {@code wallet.CreditRequested}).
     *
     * @throws AircraftNotInServiceException not in service
     * @throws AircraftAssignedException     assigned to a route
     * @throws PaymentPendingException       a money request is pending
     * @throws SaleValueChangedException     the value is below {@code minValue}
     */
    public SaleQuote sell(long minValue, RequestId saleRequestId, GameClock clock, Instant now) {
        Preconditions.requireNonNull(saleRequestId, INVALID, "saleRequestId is required");
        Preconditions.require(minValue >= 0, INVALID, "minValue must not be negative");
        requireInService("sell");
        if (assignment != null) {
            throw new AircraftAssignedException("Unassign aircraft " + registration + " before selling it");
        }
        if (pendingRequest().isPresent()) {
            throw new PaymentPendingException("Aircraft " + registration + " waits for a payment; sell it afterwards");
        }
        SaleQuote quote = saleValue(clock, now);
        if (quote.value() < minValue) {
            throw new SaleValueChangedException("Aircraft " + registration + " is now worth " + quote.value()
                    + ", below the accepted " + minValue + "; ask for a new quote");
        }
        Preconditions.require(requests.stream().noneMatch(r -> r.requestId().equals(saleRequestId)), INVALID,
                "Request id already used");
        Money value = Money.cash(quote.value());
        requests.add(MoneyRequest.settled(saleRequestId, RequestPurpose.SALE, value, now));
        status = AircraftStatus.SOLD;
        soldAt = now;
        registerEvent(new AircraftSold(UUID.randomUUID(), now, id, playerId, model.modelId(), registration, value,
                saleRequestId));
        registerEvent(new AircraftSaleCreditRequested(UUID.randomUUID(), now, id, playerId, saleRequestId, value));
        return quote;
    }

    // --- cabin -----------------------------------------------------------------------------------

    /**
     * Reconfigures the cabin. Only in service and while unassigned. Records {@link CabinConfigured}
     * unless the layout is the same.
     */
    public void configureCabin(CabinLayout newCabin, Instant now) {
        Preconditions.requireNonNull(newCabin, INVALID, "cabin is required");
        requireInService("change the cabin of");
        if (assignment != null) {
            throw new AircraftAssignedException("Unassign aircraft " + registration + " before changing its cabin");
        }
        newCabin.requireFits(model);
        if (newCabin.equals(cabin)) {
            return;
        }
        cabin = newCabin;
        registerEvent(new CabinConfigured(UUID.randomUUID(), now, id, playerId, newCabin));
    }

    // --- assignment ------------------------------------------------------------------------------

    /**
     * Assigns the aircraft to {@code route} for {@code weeklyRotations} round trips a week, placed
     * back to back from Monday 00:00 ({@link WeeklySchedule#backToBack}). A different route or week
     * than the current one is a reassignment: {@link AircraftUnassigned} ({@code player}) for the old
     * one, then {@link AircraftAssigned}. The same route and week change nothing.
     *
     * @return {@code true} if the assignment changed
     * @throws AircraftNotInServiceException not in service
     * @throws RouteNotActiveException       the route is not this player's active route
     * @throws com.airlinemanager.fleet.domain.exception.OutOfRangeException         route longer than the range
     * @throws com.airlinemanager.fleet.domain.exception.RunwayTooShortException     runway category too low
     * @throws com.airlinemanager.fleet.domain.exception.WeeklyHoursExceededException rotations do not fit a week
     * @throws AircraftWornOutException      wear at or above the take-off limit
     */
    public boolean assignTo(OwnedRoute route, int weeklyRotations, GameClock clock, Instant now) {
        return applyAssignment(route, roundTrip -> WeeklySchedule.backToBack(roundTrip, weeklyRotations), clock, now);
    }

    /**
     * Replaces the aircraft's week with {@code departures} (minutes of the week) on {@code route}:
     * the same checks as {@link #assignTo}, then the calendar's own ({@link WeeklySchedule}). Events
     * as for {@link #assignTo}; an identical week changes nothing.
     *
     * @return {@code true} if the assignment changed
     * @throws com.airlinemanager.fleet.domain.exception.InvalidScheduleException no departure, or one outside the week
     * @throws com.airlinemanager.fleet.domain.exception.ScheduleOverlapException two blocks overlap (also Sunday into Monday)
     * @throws com.airlinemanager.fleet.domain.exception.WeeklyHoursExceededException more blocks than fit a week
     */
    public boolean reschedule(OwnedRoute route, Collection<Integer> departures, GameClock clock, Instant now) {
        return applyAssignment(route, roundTrip -> WeeklySchedule.of(roundTrip, departures), clock, now);
    }

    private boolean applyAssignment(OwnedRoute route, Function<RoundTrip, WeeklySchedule> week, GameClock clock,
                                    Instant now) {
        Preconditions.requireNonNull(route, INVALID, "route is required");
        requireInService("assign");
        if (!route.isActiveFor(playerId)) {
            throw new RouteNotActiveException("Route " + route.id() + " is not an active route of this player");
        }
        FitRule.requireFits(model, route);
        RoundTrip roundTrip = RoundTrip.of(route.distanceKm(), model.cruiseKmh());
        WeeklySchedule schedule = week.apply(roundTrip);
        if (isWornOut(clock, now)) {
            throw new AircraftWornOutException("Aircraft " + registration + " is at " + wearPercent(clock, now)
                    + " % wear; a check is needed before it can fly");
        }
        Assignment next = new Assignment(route.id(), schedule);
        if (next.equals(assignment)) {
            return false;
        }
        wear = wear.rebank(assignment, clock, now);
        Instant assignedAt = now;
        if (assignment != null) {
            // The outbox relay orders by (occurredAt, eventId) and event ids are random, so the two
            // events of a reassignment must not share an instant: AircraftUnassigned has to be
            // published first (frozen 6a contract). Postgres keeps microseconds, hence 1 µs apart.
            Instant unassignedAt = now.truncatedTo(ChronoUnit.MICROS);
            assignedAt = unassignedAt.plus(1, ChronoUnit.MICROS);
            registerEvent(new AircraftUnassigned(UUID.randomUUID(), unassignedAt, id, playerId,
                    assignment.routeId(), UnassignReason.PLAYER));
        }
        assignment = next;
        registerEvent(new AircraftAssigned(UUID.randomUUID(), assignedAt, id, playerId, route.id(),
                next.weeklyRotations(), next.departures(), cabin, model.cruiseKmh(), roundTrip.minutes(),
                route.distanceKm(), model.cargoTonnes()));
        return true;
    }

    /**
     * Takes the aircraft off its route and records {@link AircraftUnassigned}.
     *
     * @return {@code false} if it was not assigned (nothing changes)
     */
    public boolean unassign(UnassignReason reason, GameClock clock, Instant now) {
        Preconditions.requireNonNull(reason, INVALID, "reason is required");
        if (assignment == null) {
            return false;
        }
        wear = wear.rebank(assignment, clock, now);
        RouteId routeId = assignment.routeId();
        assignment = null;
        registerEvent(new AircraftUnassigned(UUID.randomUUID(), now, id, playerId, routeId, reason));
        return true;
    }

    /** Unassigns with reason {@code route_closed} if the aircraft flies {@code closedRoute}. */
    public boolean unassignFromClosedRoute(RouteId closedRoute, GameClock clock, Instant now) {
        if (assignment == null || !assignment.routeId().equals(closedRoute)) {
            return false;
        }
        return unassign(UnassignReason.ROUTE_CLOSED, clock, now);
    }

    /** Unassigns with reason {@code worn_out} if the aircraft is assigned and at or above the take-off limit. */
    public boolean unassignIfWornOut(GameClock clock, Instant now) {
        if (assignment == null || !isWornOut(clock, now)) {
            return false;
        }
        return unassign(UnassignReason.WORN_OUT, clock, now);
    }

    // --- checks ----------------------------------------------------------------------------------

    /**
     * Asks the wallet for {@code cost} to do {@code check}; records {@link MaintenanceCheckRequested}.
     * The aircraft keeps flying until the check is paid.
     *
     * @throws AircraftNotInServiceException not in service
     * @throws PaymentPendingException       another money request is pending
     * @throws CheckNotNeededException       wear is not above the check threshold
     */
    public void requestCheck(CheckType check, Money cost, RequestId requestId, GameClock clock, Instant now) {
        Preconditions.requireNonNull(check, INVALID, "check is required");
        requireInService("check");
        if (pendingRequest().isPresent()) {
            throw new PaymentPendingException("Aircraft " + registration + " already waits for a payment");
        }
        if (wearBasisPoints(clock, now) <= (long) WearRules.CHECK_THRESHOLD_PERCENT * WearRules.BASIS_POINTS_PER_PERCENT) {
            throw new CheckNotNeededException("A check is allowed above " + WearRules.CHECK_THRESHOLD_PERCENT
                    + " % wear; aircraft " + registration + " is at " + wearPercent(clock, now) + " %");
        }
        Preconditions.require(requests.stream().noneMatch(r -> r.requestId().equals(requestId)), INVALID,
                "Request id already used");
        requests.add(MoneyRequest.pending(requestId, RequestPurpose.of(check), cost, now));
        registerEvent(new MaintenanceCheckRequested(UUID.randomUUID(), now, id, playerId, check, requestId, cost));
    }

    // --- derived state ---------------------------------------------------------------------------

    public long wearBasisPoints(GameClock clock, Instant now) {
        return status == AircraftStatus.IN_SERVICE ? wear.wearBasisPoints(assignment, clock, now) : 0;
    }

    /** Wear in whole percent, 0..100. */
    public int wearPercent(GameClock clock, Instant now) {
        return (int) (wearBasisPoints(clock, now) / WearRules.BASIS_POINTS_PER_PERCENT);
    }

    /** Age band 1..5. */
    public int ageBand(GameClock clock, Instant now) {
        return status == AircraftStatus.IN_SERVICE ? wear.ageBand(clock, now) : 1;
    }

    public boolean isWornOut(GameClock clock, Instant now) {
        return wearBasisPoints(clock, now) >= (long) WearRules.TAKE_OFF_LIMIT_PERCENT * WearRules.BASIS_POINTS_PER_PERCENT;
    }

    /** The check waiting for payment, if any. */
    public Optional<CheckType> pendingCheck() {
        return pendingRequest().map(r -> r.purpose().check());
    }

    public Optional<MoneyRequest> pendingRequest() {
        return requests.stream().filter(MoneyRequest::isPending).findFirst();
    }

    public MoneyRequest purchaseRequest() {
        return requests.stream().filter(r -> r.purpose() == RequestPurpose.PURCHASE).findFirst().orElseThrow();
    }

    public boolean isOwnedBy(PlayerId player) {
        return playerId.equals(player);
    }

    private void requireInService(String what) {
        if (status != AircraftStatus.IN_SERVICE) {
            throw new AircraftNotInServiceException("Cannot " + what + " aircraft " + registration + " while it is "
                    + status);
        }
    }

    private MoneyRequest request(RequestId requestId) {
        return requests.stream().filter(r -> r.requestId().equals(requestId)).findFirst()
                .orElseThrow(() -> new InvariantViolationException(REQUEST_MISMATCH,
                        "Request " + requestId + " is not a money request of aircraft " + id));
    }

    private void replace(MoneyRequest updated) {
        for (int i = 0; i < requests.size(); i++) {
            if (requests.get(i).requestId().equals(updated.requestId())) {
                requests.set(i, updated);
                return;
            }
        }
        throw new IllegalStateException("Unknown request " + updated.requestId());
    }

    public boolean hasRequest(RequestId requestId) {
        return requests.stream().anyMatch(r -> r.requestId().equals(requestId));
    }

    @Override
    public AircraftId id() { return id; }
    public PlayerId playerId() { return playerId; }
    public ModelSnapshot model() { return model; }
    public Registration registration() { return registration; }
    public Money price() { return price; }
    public CabinLayout cabin() { return cabin; }
    public AircraftStatus status() { return status; }
    public Optional<Assignment> assignment() { return Optional.ofNullable(assignment); }
    public WearState wear() { return wear; }
    public List<MoneyRequest> requests() { return List.copyOf(requests); }
    public Optional<CancelReason> cancelReason() { return Optional.ofNullable(cancelReason); }
    public Instant orderedAt() { return orderedAt; }
    public Optional<Instant> deliveredAt() { return Optional.ofNullable(deliveredAt); }
    /** When an aircraft in delivery arrives; empty in every other state. */
    public Optional<Instant> deliveryDueAt() { return Optional.ofNullable(deliveryDueAt); }
    public Optional<Instant> soldAt() { return Optional.ofNullable(soldAt); }
    /** The sale's credit request, once sold. */
    public Optional<MoneyRequest> saleRequest() {
        return requests.stream().filter(r -> r.purpose() == RequestPurpose.SALE).findFirst();
    }

    @Override
    public String toString() {
        return "Aircraft[" + id + ", " + registration + ", " + status + "]";
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Aircraft other && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
