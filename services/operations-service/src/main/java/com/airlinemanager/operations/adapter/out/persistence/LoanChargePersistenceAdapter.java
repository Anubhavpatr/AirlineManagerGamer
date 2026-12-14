package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.LoanChargeReplica;
import com.airlinemanager.operations.domain.model.LoanCharge;
import com.airlinemanager.operations.domain.model.LoanChargeStatus;
import com.airlinemanager.operations.domain.model.PlayerId;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@link LoanChargeReplica} on {@code loan_charge} (round 9, V4). */
@Repository
class LoanChargePersistenceAdapter implements LoanChargeReplica {

    private final LoanChargeSpringDataRepository repository;

    LoanChargePersistenceAdapter(LoanChargeSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean insertIfAbsent(LoanCharge c) {
        return repository.insertIfAbsent(c.loanId(), c.playerId().value(), c.weeklyPayment(), c.status().name(),
                c.changedAt()) == 1;
    }

    @Override
    public Optional<LoanCharge> findForUpdate(UUID loanId) {
        return repository.findByIdForUpdate(loanId).map(LoanChargePersistenceAdapter::toDomain);
    }

    @Override
    public void save(LoanCharge c) {
        LoanChargeJpaEntity entity = repository.findById(c.loanId())
                .orElseThrow(() -> new IllegalStateException("No loan_charge row " + c.loanId()));
        entity.apply(c.weeklyPayment(), c.status().name(), c.changedAt());
        repository.saveAndFlush(entity);
    }

    @Override
    public List<LoanCharge> findByPlayer(PlayerId playerId) {
        return repository.findByPlayerId(playerId.value()).stream().map(LoanChargePersistenceAdapter::toDomain).toList();
    }

    private static LoanCharge toDomain(LoanChargeJpaEntity e) {
        return new LoanCharge(e.getLoanId(), new PlayerId(e.getPlayerId()), e.getWeeklyPayment(),
                LoanChargeStatus.valueOf(e.getStatus()), e.getChangedAt());
    }
}
