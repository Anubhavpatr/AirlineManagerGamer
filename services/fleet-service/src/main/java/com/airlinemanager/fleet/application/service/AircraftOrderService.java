package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.AircraftOrderView;
import com.airlinemanager.fleet.application.port.in.GetAircraftOrderQuery;
import com.airlinemanager.fleet.application.port.in.GetOrderQuoteQuery;
import com.airlinemanager.fleet.application.port.in.PlaceAircraftOrderCommand;
import com.airlinemanager.fleet.application.port.in.PlaceAircraftOrderUseCase;
import com.airlinemanager.fleet.application.port.out.AircraftModelCatalogue;
import com.airlinemanager.fleet.application.port.out.AircraftOrderRepository;
import com.airlinemanager.fleet.application.port.out.DiscountCaps;
import com.airlinemanager.fleet.application.port.out.ModelUnlocks;
import com.airlinemanager.fleet.domain.exception.ModelNotFoundException;
import com.airlinemanager.fleet.domain.exception.OrderNotFoundException;
import com.airlinemanager.fleet.domain.model.AircraftModel;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.AircraftOrder;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.OrderQuote;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.PurchaseDiscount;
import com.airlinemanager.fleet.domain.model.RequestId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * Quotes, places and reads multiple-aircraft orders (round 11 brief F-a to F-c, ADR 0039).
 *
 * <p>Checks in this order: quantity (1..10), model, cabin (placing only), research gate. The gate and the
 * cap are fleet's own replicas read without a lock inside the transaction (no remote call, R2): unlocks and
 * caps only ever grow, so a read that misses a change committed a moment later only gives the older answer.
 * Placing writes one new row with a random id and its outbox row, so it takes no lock (R1).
 */
public class AircraftOrderService implements GetOrderQuoteQuery, PlaceAircraftOrderUseCase, GetAircraftOrderQuery {

    private final AircraftModelCatalogue catalogue;
    private final ModelUnlocks unlocks;
    private final DiscountCaps caps;
    private final AircraftOrderRepository orders;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public AircraftOrderService(AircraftModelCatalogue catalogue, ModelUnlocks unlocks, DiscountCaps caps,
                                AircraftOrderRepository orders, DomainEventPublisher eventPublisher, Clock clock) {
        this.catalogue = catalogue;
        this.unlocks = unlocks;
        this.caps = caps;
        this.orders = orders;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public OrderQuote quote(PlayerId playerId, AircraftModelId modelId, Integer quantity) {
        int n = PurchaseDiscount.requireQuantity(quantity);
        AircraftModel model = model(modelId);
        requireUnlocked(playerId, model);
        return OrderQuote.of(model, n, caps.find(playerId).effectiveBp());
    }

    @Override
    @Transactional
    public AircraftOrderView place(PlaceAircraftOrderCommand command) {
        int n = PurchaseDiscount.requireQuantity(command.quantity());
        AircraftModel model = model(command.modelId());
        command.cabin().requireFits(model.snapshot());
        requireUnlocked(command.playerId(), model);
        AircraftOrder order = AircraftOrder.place(AircraftOrderId.newId(), command.playerId(), model, command.cabin(),
                n, caps.find(command.playerId()).effectiveBp(), RequestId.newId(), clock.instant());
        orders.save(order);
        eventPublisher.publish(order.pullDomainEvents());
        return AircraftOrderView.of(order);
    }

    @Override
    @Transactional(readOnly = true)
    public AircraftOrderView getOrder(PlayerId playerId, AircraftOrderId orderId) {
        return orders.findById(orderId).filter(o -> o.isOwnedBy(playerId)).map(AircraftOrderView::of)
                .orElseThrow(() -> new OrderNotFoundException("Order " + orderId + " not found"));
    }

    private AircraftModel model(AircraftModelId modelId) {
        return catalogue.findById(modelId)
                .orElseThrow(() -> new ModelNotFoundException("No aircraft model " + modelId));
    }

    private void requireUnlocked(PlayerId playerId, AircraftModel model) {
        if (model.isGated()) {
            model.requireUnlockedFor(unlocks.unlockedBy(playerId)); // fleet.model_locked (409)
        }
    }
}
