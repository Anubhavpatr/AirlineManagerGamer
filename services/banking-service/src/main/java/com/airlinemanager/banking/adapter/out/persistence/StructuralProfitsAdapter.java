package com.airlinemanager.banking.adapter.out.persistence;

import com.airlinemanager.banking.application.port.out.StructuralProfits;
import com.airlinemanager.banking.domain.model.PlayerId;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Optional;

/** The {@code structural_profit_day} replica. Lock site (ADR 0019): the insert-if-absent (PK). */
@Repository
class StructuralProfitsAdapter implements StructuralProfits {

    private final StructuralProfitDaySpringDataRepository repository;

    StructuralProfitsAdapter(StructuralProfitDaySpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean insertIfAbsent(PlayerId playerId, LocalDate gameDay, long structuralProfit) {
        return repository.insertIfAbsent(playerId.value(), gameDay, structuralProfit) == 1;
    }

    @Override
    public Optional<Long> find(PlayerId playerId, LocalDate gameDay) {
        return repository.findById(new StructuralProfitDayJpaEntity.Key(playerId.value(), gameDay))
                .map(StructuralProfitDayJpaEntity::getStructuralProfit);
    }

    @Override
    public boolean anyBetween(PlayerId playerId, LocalDate from, LocalDate to) {
        return repository.existsByPlayerIdAndGameDayBetween(playerId.value(), from, to);
    }
}
