package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.PayrollRateReplica;
import com.airlinemanager.operations.domain.model.PayrollRate;
import com.airlinemanager.operations.domain.model.PlayerId;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** {@link PayrollRateReplica} on {@code payroll_rate} (round 10, V5). */
@Repository
class PayrollRatePersistenceAdapter implements PayrollRateReplica {

    private final PayrollRateSpringDataRepository repository;

    PayrollRatePersistenceAdapter(PayrollRateSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean insertIfAbsent(PayrollRate r) {
        return repository.insertIfAbsent(r.playerId().value(), r.dailyPayroll(), r.changedAt()) == 1;
    }

    @Override
    public Optional<PayrollRate> findForUpdate(PlayerId playerId) {
        return repository.findByIdForUpdate(playerId.value()).map(PayrollRatePersistenceAdapter::toDomain);
    }

    @Override
    public void save(PayrollRate r) {
        PayrollRateJpaEntity entity = repository.findById(r.playerId().value())
                .orElseThrow(() -> new IllegalStateException("No payroll_rate row " + r.playerId()));
        entity.apply(r.dailyPayroll(), r.changedAt());
        repository.saveAndFlush(entity);
    }

    @Override
    public Optional<PayrollRate> find(PlayerId playerId) {
        return repository.findById(playerId.value()).map(PayrollRatePersistenceAdapter::toDomain);
    }

    private static PayrollRate toDomain(PayrollRateJpaEntity e) {
        return new PayrollRate(new PlayerId(e.getPlayerId()), e.getDailyPayroll(), e.getChangedAt());
    }
}
