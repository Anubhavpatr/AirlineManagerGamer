package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.fleet.domain.event.AircraftAssigned;
import com.airlinemanager.fleet.domain.event.AircraftDelivered;
import com.airlinemanager.fleet.domain.event.AircraftOrderCancelled;
import com.airlinemanager.fleet.domain.event.AircraftOrdered;
import com.airlinemanager.fleet.domain.event.AircraftPaymentRequested;
import com.airlinemanager.fleet.domain.event.AircraftRefundRequested;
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
 * One plane owned by a player (ADR 0011). Bought through a choreographed saga with the wallet:
 *
 * <pre>
 * PENDING_PAYMENT ──purchase paid──────► IN_SERVICE
 *        ├──purchase rejected──────────► CANCELLED
 *        └──payment timeout────────────► CANCELLED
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

    private Aircraft(AircraftId id, PlayerId playerId, ModelSnapshot model, Registration registration, Money price,
                     CabinLayout cabin, AircraftStatus status, Assignment assignment, WearState wear,
                     List<MoneyRequest> requests, CancelReason cancelReason, Instant orderedAt, Instant deliveredAt) {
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
        Preconditions.require((status == AircraftStatus.IN_SERVICE) == (deliveredAt != null), INVALID,
                "Exactly the aircraft in service have been delivered");
        this.assignment = assignment;
        this.cancelReason = cancelReason;
        this.deliveredAt = deliveredAt;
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
                AircraftStatus.PENDING_PAYMENT, null, WearState.newAt(now), List.of(purchase), null, now, null);
        aircraft.registerEvent(new AircraftOrdered(UUID.randomUUID(), now, id, playerId, snapshot.modelId(),
                model.price(), purchaseRequestId));
        aircraft.registerEvent(new AircraftPaymentRequested(UUID.randomUUID(), now, id, playerId, purchaseRequestId,
                model.price()));
        return aircraft;
    }

    /** Rehydrates from persistence. Records no events. */
    public static Aircraft restore(AircraftId id, PlayerId playerId, ModelSnapshot model, Registration registration,
                                   Money price, CabinLayout cabin, AircraftStatus status, Assignment assignment,
                                   WearState wear, List<MoneyRequest> requests, CancelReason cancelReason,
                                   Instant orderedAt, Instant deliveredAt) {
        return new Aircraft(id, playerId, model, registration, price, cabin, status, assignment, wear, requests,
                cancelReason, orderedAt, deliveredAt);
    }

    // --- payments --------------------------------------------------------------------------------

    /**
     * The wallet took the money for {@code requestId}.
     * <ul>
     *   <li>Pending purchase: {@code IN_SERVICE}, {@link AircraftDelivered}.</li>
     *   <li>Pending check: wear reset (Check D: age too), {@link MaintenanceCheckCompleted}.</li>
     *   <li>Expired request, the first time: {@link AircraftRefundRequested} under a new request id.</li>
     *   <li>Anything else: a repeat; nothing changes.</li>
     * </ul>
     *
     * @throws InvariantViolationException {@value #REQUEST_MISMATCH} if {@code requestId} is not one of this aircraft's
     */
    public PaymentOutcome confirmPayment(RequestId requestId, Instant now) {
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
            status = AircraftStatus.IN_SERVICE;
            deliveredAt = now;
            wear = WearState.newAt(now);
            registerEvent(new AircraftDelivered(UUID.randomUUID(), now, id, playerId, model.modelId(), model.name(),
                    registration, cabin));
            return PaymentOutcome.DELIVERED;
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
                next.weeklyRotations(), next.departures()));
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
