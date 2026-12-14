package com.airlinemanager.fleet.adapter.out.persistence;

import com.airlinemanager.fleet.application.port.out.DiscountCaps;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.PurchaseDiscount;
import com.airlinemanager.fleet.domain.model.PurchaseDiscountCap;
import org.springframework.stereotype.Repository;

/** {@link DiscountCaps} on {@code purchase_discount_cap} (V8, ADR 0039). */
@Repository
class DiscountCapsPersistenceAdapter implements DiscountCaps {

    private final PurchaseDiscountCapSpringDataRepository repository;

    DiscountCapsPersistenceAdapter(PurchaseDiscountCapSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public PurchaseDiscountCap find(PlayerId playerId) {
        return repository.findById(playerId.value()).map(DiscountCapsPersistenceAdapter::toDomain)
                .orElseGet(() -> PurchaseDiscountCap.base(playerId));
    }

    @Override
    public PurchaseDiscountCap lockOrCreate(PlayerId playerId) {
        repository.insertIfAbsent(playerId.value(), PurchaseDiscount.BASE_CAP_BP);
        return repository.findByIdForUpdate(playerId.value()).map(DiscountCapsPersistenceAdapter::toDomain)
                .orElseThrow(() -> new IllegalStateException("No purchase discount cap row for " + playerId));
    }

    @Override
    public void save(PurchaseDiscountCap cap) {
        PurchaseDiscountCapJpaEntity entity = repository.findById(cap.playerId().value())
                .orElseThrow(() -> new IllegalStateException("Save after lockOrCreate only: " + cap.playerId()));
        entity.apply(cap.capBp(), cap.completedAt());
        repository.saveAndFlush(entity);
    }

    private static PurchaseDiscountCap toDomain(PurchaseDiscountCapJpaEntity e) {
        return new PurchaseDiscountCap(new PlayerId(e.getPlayerId()), e.getCapBp(), e.getCompletedAt());
    }
}
