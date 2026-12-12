package com.airlinemanager.research.adapter.out.persistence;

import com.airlinemanager.research.application.port.out.ResearchCursors;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.ResearchCursor;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** {@code research_cursor}; inserted under the profile's advisory lock (see {@code PlayerResearchPersistenceAdapter}). */
@Repository
class ResearchCursorPersistenceAdapter implements ResearchCursors {

    private final ResearchCursorSpringDataRepository repository;

    ResearchCursorPersistenceAdapter(ResearchCursorSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean exists(PlayerId playerId) {
        return repository.existsById(playerId.value());
    }

    @Override
    public void insert(ResearchCursor cursor) {
        repository.saveAndFlush(ResearchCursorJpaEntity.newRow(cursor.playerId().value(), cursor.lastCreditedGameDay()));
    }

    @Override
    public List<PlayerId> claimDueSkipLocked(PlayerId after, LocalDate today, int limit) {
        return repository.claimDueSkipLocked(after == null ? PlayerResearchPersistenceAdapter.BEFORE_ALL : after.value(),
                today, limit).stream().map(e -> new PlayerId(e.getId())).toList();
    }

    @Override
    public Optional<ResearchCursor> findForUpdateSkipLocked(PlayerId playerId) {
        return repository.findForUpdateSkipLocked(playerId.value())
                .map(e -> new ResearchCursor(new PlayerId(e.getId()), e.getLastCreditedGameDay()));
    }

    @Override
    public void save(ResearchCursor cursor) {
        ResearchCursorJpaEntity entity = repository.findById(cursor.playerId().value())
                .orElseThrow(() -> new IllegalStateException("No research cursor for " + cursor.playerId()));
        entity.apply(cursor.lastCreditedGameDay());
        repository.saveAndFlush(entity);
    }
}
