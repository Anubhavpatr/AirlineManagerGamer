package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.FulfilOrdersUseCase;
import com.airlinemanager.fleet.application.port.out.AircraftModelCatalogue;
import com.airlinemanager.fleet.application.port.out.AircraftOrderRepository;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModel;
import com.airlinemanager.fleet.domain.model.AircraftOrder;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.DeliveryTimes;
import com.airlinemanager.fleet.domain.model.Registration;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * Creates the aircraft of paid orders, one per mini transaction (round 11 brief F-b, ADR 0039).
 *
 * <p>Lock order of {@link #fulfilNext}: <b>the order row</b> ({@code FOR UPDATE SKIP LOCKED}; held
 * elsewhere = skipped), then the player's registration advisory xact lock ({@code fleet.registration}, the
 * existing guard of unique registrations), then <b>the new aircraft row</b> (insert; its v5 id
 * {@code order:<orderId>:<n>} makes the primary key the backstop against a duplicate). The aircraft and
 * {@code created += 1} commit together, so a crash between two aircraft resumes at the next one.
 */
public class OrderFulfilmentService implements FulfilOrdersUseCase {

    private final AircraftOrderRepository orders;
    private final AircraftRepository aircraft;
    private final AircraftModelCatalogue catalogue;
    private final DomainEventPublisher eventPublisher;
    private final RandomGenerator random;
    private final Clock clock;
    private final DeliveryTimes deliveryTimes;

    public OrderFulfilmentService(AircraftOrderRepository orders, AircraftRepository aircraft,
                                  AircraftModelCatalogue catalogue, DomainEventPublisher eventPublisher,
                                  RandomGenerator random, Clock clock, DeliveryTimes deliveryTimes) {
        this.orders = orders;
        this.aircraft = aircraft;
        this.catalogue = catalogue;
        this.eventPublisher = eventPublisher;
        this.random = random;
        this.clock = clock;
        this.deliveryTimes = Objects.requireNonNull(deliveryTimes, "deliveryTimes");
    }

    @Override
    @Transactional
    public List<AircraftOrderId> claimPaid(AircraftOrderId after, int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
        return orders.claimPaidSkipLocked(after, limit);
    }

    @Override
    @Transactional
    public Step fulfilNext(AircraftOrderId orderId) {
        Optional<AircraftOrder> found = orders.findByIdForUpdateSkipLocked(orderId);
        if (found.isEmpty()) {
            return Step.HELD_ELSEWHERE; // or gone; the claim saw it, so it is held
        }
        AircraftOrder order = found.get();
        if (!order.hasAircraftToCreate()) {
            return Step.NOTHING_TO_DO;
        }
        AircraftModel model = catalogue.findById(order.modelId())
                .orElseThrow(() -> new IllegalStateException("Order " + orderId + " names model " + order.modelId()
                        + ", which is not in the catalogue"));
        aircraft.lockRegistrations(order.playerId());
        Registration registration = Registrations.free(aircraft, order.playerId(), random);
        Instant now = clock.instant();
        AircraftId id = order.nextAircraftId();
        Aircraft plane = Aircraft.fromPaidOrder(id, order.playerId(), model, order.cabin(), registration,
                order.unitPrice(), order.requestId(), order.nextPurchaseRequestId(), deliveryTimes, now);
        aircraft.insert(plane);
        boolean completed = order.recordAircraftCreated(id);
        orders.save(order);
        eventPublisher.publish(plane.pullDomainEvents());
        eventPublisher.publish(order.pullDomainEvents());
        return completed ? Step.COMPLETED : Step.CREATED;
    }
}
