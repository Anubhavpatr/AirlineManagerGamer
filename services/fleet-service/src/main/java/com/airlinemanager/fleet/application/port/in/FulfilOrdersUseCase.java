package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftOrderId;

import java.util.List;

/**
 * The {@code fleet.order-fulfilment} job's work (ADR 0039): a short claim transaction, then one mini
 * transaction per aircraft.
 */
public interface FulfilOrdersUseCase {

    /** At most this many orders per claim (ADR 0019). */
    int MAX_BATCH = 25;

    /**
     * Short transaction: ids of up to {@code limit} (at most {@link #MAX_BATCH}) {@code PAID} orders after
     * {@code after} ({@code null} = from the start), claimed with {@code FOR UPDATE SKIP LOCKED}.
     */
    List<AircraftOrderId> claimPaid(AircraftOrderId after, int limit);

    /**
     * One mini transaction: locks the order ({@code SKIP LOCKED}), re-checks it in the domain, creates its next
     * aircraft (already paid, {@code IN_DELIVERY}) and counts it.
     */
    Step fulfilNext(AircraftOrderId orderId);

    enum Step {
        /** One aircraft created; the order still has aircraft to create. */
        CREATED,
        /** One aircraft created; it was the order's last: {@code COMPLETED}. */
        COMPLETED,
        /** The order is not (or no longer) paid with aircraft left, or it is gone. */
        NOTHING_TO_DO,
        /** Another transaction holds the order: skipped until the next run. */
        HELD_ELSEWHERE;

        public boolean createdAircraft() {
            return this == CREATED || this == COMPLETED;
        }
    }
}
