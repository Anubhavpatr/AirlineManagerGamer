package com.airlinemanager.fleet.application.port.out;

import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.Registration;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.RouteId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AircraftRepository {

    /**
     * Transaction-scoped lock on the player's registrations: blocks while another transaction of the
     * same player creates an aircraft. Call before {@link #registrationExists} (ADR 0001).
     */
    void lockRegistrations(PlayerId playerId);

    boolean registrationExists(PlayerId playerId, Registration registration);

    /** Plain read, no lock. For queries and pre-checks. */
    Optional<Aircraft> findById(AircraftId id);

    /** {@code SELECT … FOR UPDATE}: for use cases that change the aircraft (ADR 0001). */
    Optional<Aircraft> findByIdForUpdate(AircraftId id);

    /**
     * {@code SELECT … FOR UPDATE SKIP LOCKED}: the aircraft locked, or empty if it does not exist or
     * another transaction holds it (a job then skips it and checks again next run, ADR 0019).
     */
    Optional<Aircraft> findByIdForUpdateSkipLocked(AircraftId id);

    /**
     * Claims up to {@code limit} aircraft whose pending money request was made at or before
     * {@code cutoff}, oldest request first, with {@code FOR UPDATE SKIP LOCKED}: aircraft locked by
     * another transaction are skipped, so concurrent runs take disjoint rows. Call inside the
     * transaction that changes them (ADR 0019).
     */
    List<Aircraft> findOverdueForUpdateSkipLocked(Instant cutoff, int limit);

    /**
     * Claims up to {@code limit} aircraft {@code IN_DELIVERY} whose delivery is due at {@code now},
     * earliest due first, with {@code FOR UPDATE SKIP LOCKED}: aircraft locked by another transaction
     * are skipped, so concurrent runs take disjoint rows. Call inside the transaction that changes them
     * (ADR 0019, ADR 0020).
     */
    List<Aircraft> findDeliveryDueForUpdateSkipLocked(Instant now, int limit);

    /** The aircraft that made the money request {@code requestId} (any purpose), locked with {@code PESSIMISTIC_WRITE}. */
    Optional<Aircraft> findByRequestIdForUpdate(RequestId requestId);

    /** Every aircraft of the player (every status, sold ones too), newest first. */
    List<Aircraft> findByPlayer(PlayerId playerId);

    /** Ids of aircraft with a money request still pending that was made at or before {@code cutoff}, oldest first. */
    List<AircraftId> findWithPendingRequestAtOrBefore(Instant cutoff, int limit);

    /** Ids of aircraft assigned to {@code routeId}. Read without locks. */
    List<AircraftId> findAssignedTo(RouteId routeId);

    /** Ids of assigned aircraft in id order, after {@code after} (exclusive, {@code null} = from the start). */
    List<AircraftId> findAssigned(AircraftId after, int limit);

    /**
     * Inserts or updates the aircraft and its money requests.
     *
     * @throws com.airlinemanager.fleet.domain.exception.PaymentPendingException if the unique index on
     *         pending requests rejects a second pending request (backstop to the row lock)
     */
    Aircraft save(Aircraft aircraft);

    /**
     * Inserts a new aircraft; never updates. An existing id fails on the primary key (a
     * {@code DataIntegrityViolationException}), the backstop of the order fulfilment's v5 ids (ADR 0039).
     */
    Aircraft insert(Aircraft aircraft);
}
