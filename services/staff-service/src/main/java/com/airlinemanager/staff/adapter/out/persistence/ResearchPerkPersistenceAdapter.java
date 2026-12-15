package com.airlinemanager.staff.adapter.out.persistence;

import com.airlinemanager.staff.application.port.out.ResearchPerkRepository;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.ResearchPerkRecord;
import com.airlinemanager.staff.domain.model.ResearchPerks;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * {@link ResearchPerkRepository} on {@code research_perk} (round 13, V3). Lock site (ADR 0019): the first row of a
 * player by {@code INSERT … ON CONFLICT DO NOTHING}, a later event under {@code PESSIMISTIC_WRITE} on that row.
 */
@Repository
class ResearchPerkPersistenceAdapter implements ResearchPerkRepository {

    private final ResearchPerkSpringDataRepository repository;

    ResearchPerkPersistenceAdapter(ResearchPerkSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean insertIfAbsent(ResearchPerkRecord r) {
        ResearchPerks p = r.perks();
        return repository.insertIfAbsent(r.playerId().value(), p.hiringDiscountPercent(), p.trainingDiscountPercent(),
                p.managerCoverBonus(), r.updatedAt()) == 1;
    }

    @Override
    public Optional<ResearchPerkRecord> findForUpdate(PlayerId playerId) {
        return repository.findForUpdate(playerId.value())
                .map(e -> new ResearchPerkRecord(playerId, perks(e), e.getUpdatedAt()));
    }

    @Override
    public void save(ResearchPerkRecord r) {
        ResearchPerkJpaEntity entity = repository.findById(r.playerId().value())
                .orElseThrow(() -> new IllegalStateException("No research_perk row " + r.playerId()));
        ResearchPerks p = r.perks();
        entity.apply(p.hiringDiscountPercent(), p.trainingDiscountPercent(), p.managerCoverBonus(), r.updatedAt());
        repository.saveAndFlush(entity);
    }

    @Override
    public ResearchPerks perksOf(PlayerId playerId) {
        return repository.findById(playerId.value()).map(ResearchPerkPersistenceAdapter::perks)
                .orElse(ResearchPerks.NONE);
    }

    private static ResearchPerks perks(ResearchPerkJpaEntity e) {
        return new ResearchPerks(e.getHiringDiscountPercent(), e.getTrainingDiscountPercent(),
                e.getManagerCoverBonus());
    }
}
