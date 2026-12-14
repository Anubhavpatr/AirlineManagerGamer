package com.airlinemanager.fleet.application.port.out;

import com.airlinemanager.fleet.domain.model.AircraftOrder;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.RequestId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Multiple-aircraft orders ({@code aircraft_order}, round 11, ADR 0039). */
public interface AircraftOrderRepository {

    /** Plain read, no lock. For queries. */
    Optional<AircraftOrder> findById(AircraftOrderId id);

    /**
     * {@code SELECT … FOR UPDATE SKIP LOCKED}: the order locked, or empty if it does not exist or another
     * transaction holds it (the fulfilment job then skips it until its next run, ADR 0019).
     */
    Optional<AircraftOrder> findByIdForUpdateSkipLocked(AircraftOrderId id);

    /** The order whose debit is {@code requestId}, locked with {@code PESSIMISTIC_WRITE}; empty if none. */
    Optional<AircraftOrder> findByRequestIdForUpdate(RequestId requestId);

    /**
     * The fulfilment claim: ids of up to {@code limit} {@code PAID} orders with an id above {@code after}
     * ({@code null} = from the start), in id order, {@code FOR UPDATE SKIP LOCKED}. Call in a short claim
     * transaction; each step then locks its order again.
     */
    List<AircraftOrderId> claimPaidSkipLocked(AircraftOrderId after, int limit);

    /**
     * The payment-timeout claim: up to {@code limit} {@code PAYMENT_PENDING} orders requested at or before
     * {@code cutoff}, oldest first, {@code FOR UPDATE SKIP LOCKED}. Call inside the transaction that changes them.
     */
    List<AircraftOrder> findOverdueForUpdateSkipLocked(Instant cutoff, int limit);

    /** Inserts a new order or updates a loaded one. */
    AircraftOrder save(AircraftOrder order);
}
