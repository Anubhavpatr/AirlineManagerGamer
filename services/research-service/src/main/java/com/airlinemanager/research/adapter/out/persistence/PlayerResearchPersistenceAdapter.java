package com.airlinemanager.research.adapter.out.persistence;

import com.airlinemanager.outbox.AdvisoryLocks;
import com.airlinemanager.research.application.port.out.PlayerResearchRepository;
import com.airlinemanager.research.domain.model.ItemStatus;
import com.airlinemanager.research.domain.model.PaymentStatus;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.PlayerResearch;
import com.airlinemanager.research.domain.model.RequestId;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.ResearchPayment;
import com.airlinemanager.research.domain.model.ResearchProgress;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Maps {@link PlayerResearch} to {@code player_research} and its two child tables. */
@Repository
class PlayerResearchPersistenceAdapter implements PlayerResearchRepository {

    static final String LOCK_NAMESPACE = "research.cursor";
    /** The smallest UUID: "from the start" for the keyset claims. */
    static final UUID BEFORE_ALL = new UUID(0, 0);

    private final PlayerResearchSpringDataRepository repository;
    private final EntityManager entityManager;

    PlayerResearchPersistenceAdapter(PlayerResearchSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public void lockForCreation(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(LOCK_NAMESPACE, playerId.toString()));
    }

    @Override
    public Optional<PlayerResearch> find(PlayerId playerId) {
        return repository.findById(playerId.value()).map(PlayerResearchPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<PlayerResearch> findForUpdate(PlayerId playerId) {
        return repository.findForUpdate(playerId.value()).map(PlayerResearchPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<PlayerResearch> findForUpdateSkipLocked(PlayerId playerId) {
        return repository.findForUpdateSkipLocked(playerId.value()).map(PlayerResearchPersistenceAdapter::toDomain);
    }

    @Override
    public void insert(PlayerResearch research) {
        PlayerResearchJpaEntity entity = PlayerResearchJpaEntity.newRow(research.playerId().value(),
                research.createdAt());
        entity.replaceChildren(progressRows(research), paymentRows(research));
        repository.saveAndFlush(entity);
    }

    @Override
    public void save(PlayerResearch research) {
        PlayerResearchJpaEntity entity = repository.findById(research.playerId().value())
                .orElseThrow(() -> new IllegalStateException("No research profile of " + research.playerId()));
        entity.replaceChildren(progressRows(research), paymentRows(research));
        repository.saveAndFlush(entity);
    }

    @Override
    public Optional<PlayerId> findPlayerByPaymentRequest(RequestId requestId) {
        return repository.findPlayerByPaymentRequest(requestId.value()).stream().findFirst().map(PlayerId::new);
    }

    @Override
    public List<PlayerId> claimCompletionDueSkipLocked(PlayerId after, Instant now, int limit) {
        return repository.claimCompletionDueSkipLocked(keyset(after), now, limit).stream()
                .map(e -> new PlayerId(e.getId())).toList();
    }

    @Override
    public List<PlayerId> claimPaymentOverdueSkipLocked(PlayerId after, Instant cutoff, int limit) {
        return repository.claimPaymentOverdueSkipLocked(keyset(after), cutoff, limit).stream()
                .map(e -> new PlayerId(e.getId())).toList();
    }

    private static UUID keyset(PlayerId after) {
        return after == null ? BEFORE_ALL : after.value();
    }

    private static List<ResearchProgressEmbeddable> progressRows(PlayerResearch research) {
        return research.progress().stream().map(p -> new ResearchProgressEmbeddable(p.researchId().value(),
                p.status().name(), p.cost(), p.request().map(RequestId::value).orElse(null), p.requestedAt(),
                p.startedAt(), p.completesAt(), p.completedAt())).toList();
    }

    private static List<ResearchPaymentEmbeddable> paymentRows(PlayerResearch research) {
        return research.payments().stream().map(p -> new ResearchPaymentEmbeddable(p.requestId().value(),
                p.researchId().value(), p.attempt(), p.amount(), p.status().name(), p.requestedAt(), p.resolvedAt(),
                p.refund().map(RequestId::value).orElse(null))).toList();
    }

    static PlayerResearch toDomain(PlayerResearchJpaEntity e) {
        List<ResearchProgress> progress = e.getProgress().stream().map(p -> new ResearchProgress(
                new ResearchId(p.getResearchId()), ItemStatus.valueOf(p.getStatus()), p.getCost(),
                p.getRequestId() == null ? null : new RequestId(p.getRequestId()), p.getRequestedAt(),
                p.getStartedAt(), p.getCompletesAt(), p.getCompletedAt())).toList();
        List<ResearchPayment> payments = e.getPayments().stream()
                .sorted((a, b) -> a.getRequestedAt().compareTo(b.getRequestedAt()))
                .map(p -> new ResearchPayment(new RequestId(p.getRequestId()), new ResearchId(p.getResearchId()),
                        p.getAttempt(), p.getAmount(), PaymentStatus.valueOf(p.getStatus()), p.getRequestedAt(),
                        p.getResolvedAt(), p.getRefundRequestId() == null ? null : new RequestId(p.getRefundRequestId())))
                .toList();
        return PlayerResearch.restore(new PlayerId(e.getId()), e.getCreatedAt(), progress, payments);
    }
}
