package com.airlinemanager.research.adapter.out.persistence;

import com.airlinemanager.outbox.AdvisoryLocks;
import com.airlinemanager.research.application.port.out.LabConversionRepository;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.LabConversion;
import com.airlinemanager.research.domain.model.LabStatus;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Maps {@link LabConversion} to {@code lab_conversion}. */
@Repository
class LabConversionPersistenceAdapter implements LabConversionRepository {

    static final String LOCK_NAMESPACE = "research.lab";

    private final LabConversionSpringDataRepository repository;
    private final EntityManager entityManager;

    LabConversionPersistenceAdapter(LabConversionSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public void lockForCreation(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(LOCK_NAMESPACE, playerId.toString()));
    }

    @Override
    public boolean hasLiveConversionOn(PlayerId playerId, LocalDate gameDay) {
        return repository.existsLive(playerId.value(), gameDay);
    }

    @Override
    public Optional<LabConversion> findById(ConversionId id) {
        return repository.findById(id.value()).map(LabConversionPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<LabConversion> findByRequestIdForUpdate(RequestId requestId) {
        return repository.findByRequestIdForUpdate(requestId.value()).map(LabConversionPersistenceAdapter::toDomain);
    }

    @Override
    public List<ConversionId> claimOverdueSkipLocked(ConversionId after, Instant cutoff, int limit) {
        return repository.claimOverdueSkipLocked(after == null ? PlayerResearchPersistenceAdapter.BEFORE_ALL
                : after.value(), cutoff, limit).stream().map(e -> new ConversionId(e.getId())).toList();
    }

    @Override
    public Optional<LabConversion> findForUpdateSkipLocked(ConversionId id) {
        return repository.findForUpdateSkipLocked(id.value()).map(LabConversionPersistenceAdapter::toDomain);
    }

    @Override
    public void save(LabConversion c) {
        LabConversionJpaEntity entity = repository.findById(c.id().value()).orElseGet(() ->
                LabConversionJpaEntity.newRow(c.id().value(), c.playerId().value(), c.gameDay(), c.rp(),
                        c.ratePerMille(), c.cash(), c.debitRequestId().value(), c.creditRequestId().value(),
                        c.requestedAt()));
        entity.apply(c.status().name(), c.refundRequestId().map(RequestId::value).orElse(null),
                c.cancelReason().orElse(null), c.completedAt().orElse(null), c.cancelledAt().orElse(null));
        repository.saveAndFlush(entity);
    }

    static LabConversion toDomain(LabConversionJpaEntity e) {
        return LabConversion.restore(new ConversionId(e.getId()), new PlayerId(e.getPlayerId()), e.getGameDay(),
                e.getRp(), e.getRatePerMille(), e.getCash(), LabStatus.valueOf(e.getStatus()),
                new RequestId(e.getDebitRequestId()), new RequestId(e.getCreditRequestId()),
                e.getRefundRequestId() == null ? null : new RequestId(e.getRefundRequestId()), e.getCancelReason(),
                e.getRequestedAt(), e.getCompletedAt(), e.getCancelledAt());
    }
}
