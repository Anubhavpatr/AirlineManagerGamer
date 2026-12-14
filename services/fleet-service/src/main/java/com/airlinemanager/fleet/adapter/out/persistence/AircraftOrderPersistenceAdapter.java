package com.airlinemanager.fleet.adapter.out.persistence;

import com.airlinemanager.fleet.application.port.out.AircraftOrderRepository;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.AircraftOrder;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.OrderStatus;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestId;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@link AircraftOrderRepository} on {@code aircraft_order} (V8, ADR 0039). */
@Repository
class AircraftOrderPersistenceAdapter implements AircraftOrderRepository {

    /** Below every random and v5 UUID when compared as PostgreSQL {@code uuid}. */
    static final UUID FIRST = new UUID(0L, 0L);

    private final AircraftOrderSpringDataRepository repository;

    AircraftOrderPersistenceAdapter(AircraftOrderSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<AircraftOrder> findById(AircraftOrderId id) {
        return repository.findById(id.value()).map(AircraftOrderPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<AircraftOrder> findByIdForUpdateSkipLocked(AircraftOrderId id) {
        return repository.findByIdForUpdateSkipLocked(id.value()).map(AircraftOrderPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<AircraftOrder> findByRequestIdForUpdate(RequestId requestId) {
        return repository.findByRequestIdForUpdate(requestId.value()).map(AircraftOrderPersistenceAdapter::toDomain);
    }

    @Override
    public List<AircraftOrderId> claimPaidSkipLocked(AircraftOrderId after, int limit) {
        return repository.claimPaidSkipLocked(after == null ? FIRST : after.value(), limit).stream()
                .map(AircraftOrderId::new).toList();
    }

    @Override
    public List<AircraftOrder> findOverdueForUpdateSkipLocked(Instant cutoff, int limit) {
        return repository.findOverdueForUpdateSkipLocked(cutoff, limit).stream()
                .map(AircraftOrderPersistenceAdapter::toDomain).toList();
    }

    /** Updates the managed row when loaded in this transaction, otherwise inserts; flushes. */
    @Override
    public AircraftOrder save(AircraftOrder order) {
        AircraftOrderJpaEntity entity = repository.findById(order.id().value()).orElseGet(() -> {
            CabinLayout cabin = order.cabin();
            return AircraftOrderJpaEntity.newRow(order.id().value(), order.playerId().value(), order.modelId().code(),
                    cabin.economy(), cabin.business(), cabin.first(), order.quantity(), order.unitPrice().amount(),
                    order.discountBp(), order.total().amount(), order.requestId().value(), order.requestedAt());
        });
        entity.apply(order.status().name(), order.created(), order.resolvedAt().orElse(null),
                order.refundRequestId().map(RequestId::value).orElse(null));
        repository.saveAndFlush(entity);
        return order;
    }

    static AircraftOrder toDomain(AircraftOrderJpaEntity e) {
        return AircraftOrder.restore(new AircraftOrderId(e.getOrderId()), new PlayerId(e.getPlayerId()),
                new AircraftModelId(e.getModelId()), new CabinLayout(e.getEconomy(), e.getBusiness(), e.getFirst()),
                e.getQuantity(), Money.cash(e.getUnitPrice()), e.getDiscountBp(), Money.cash(e.getTotal()),
                new RequestId(e.getRequestId()), OrderStatus.valueOf(e.getStatus()), e.getCreated(),
                e.getRequestedAt(), e.getResolvedAt(),
                e.getRefundRequestId() == null ? null : new RequestId(e.getRefundRequestId()));
    }
}
