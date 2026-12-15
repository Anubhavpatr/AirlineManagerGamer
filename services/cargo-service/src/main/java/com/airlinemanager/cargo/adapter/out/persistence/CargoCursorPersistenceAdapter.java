package com.airlinemanager.cargo.adapter.out.persistence;

import com.airlinemanager.cargo.application.port.out.CargoCursorRepository;
import com.airlinemanager.cargo.domain.model.CargoCursor;
import com.airlinemanager.cargo.domain.model.PlayerId;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Maps {@link CargoCursor}. Lock sites (ADR 0019): the claim and the per-player row ({@code FOR UPDATE SKIP LOCKED}). */
@Repository
class CargoCursorPersistenceAdapter implements CargoCursorRepository {

    /** The smallest UUID: "from the start" for the keyset claim. */
    static final UUID BEFORE_ALL = new UUID(0, 0);

    private final CargoCursorSpringDataRepository repository;
    private final Clock clock;

    CargoCursorPersistenceAdapter(CargoCursorSpringDataRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public boolean insertIfAbsent(CargoCursor c) {
        return repository.insertIfAbsent(c.playerId().value(), c.nextGameDay(), clock.instant()) == 1;
    }

    @Override
    public List<PlayerId> claimDueSkipLocked(PlayerId after, LocalDate lastCompleteDay, int limit) {
        return repository.claimDueSkipLocked(after == null ? BEFORE_ALL : after.value(), lastCompleteDay, limit)
                .stream().map(PlayerId::new).toList();
    }

    @Override
    public Optional<CargoCursor> findForUpdateSkipLocked(PlayerId playerId) {
        return repository.findForUpdateSkipLocked(playerId.value())
                .map(e -> new CargoCursor(new PlayerId(e.getPlayerId()), e.getNextGameDay()));
    }

    @Override
    public void save(CargoCursor c) {
        CargoCursorJpaEntity row = repository.findById(c.playerId().value())
                .orElseThrow(() -> new IllegalStateException("No cargo_cursor " + c.playerId()));
        row.apply(c.nextGameDay(), clock.instant());
        repository.saveAndFlush(row);
    }
}
