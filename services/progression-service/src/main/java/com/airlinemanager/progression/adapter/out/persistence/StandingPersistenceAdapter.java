package com.airlinemanager.progression.adapter.out.persistence;

import com.airlinemanager.outbox.AdvisoryLocks;
import com.airlinemanager.progression.application.port.out.StandingRepository;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.Standing;
import com.airlinemanager.progression.domain.model.StandingDay;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Standings and their days. The days are children of the standing row and change only under its lock. */
@Repository
class StandingPersistenceAdapter implements StandingRepository {

    static final String LOCK_NAMESPACE = "progression.standing";

    private final StandingSpringDataRepository standings;
    private final StandingDaySpringDataRepository days;
    private final EntityManager entityManager;
    private final Clock clock;

    StandingPersistenceAdapter(StandingSpringDataRepository standings, StandingDaySpringDataRepository days,
                               EntityManager entityManager, Clock clock) {
        this.standings = standings;
        this.days = days;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Override
    public Optional<Standing> findByIdForUpdate(PlayerId playerId) {
        return standings.findByIdForUpdate(playerId.value()).map(this::toDomain);
    }

    @Override
    public void lockFirstInsert(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(LOCK_NAMESPACE, playerId.toString()));
    }

    @Override
    public void save(Standing standing) {
        UUID id = standing.playerId().value();
        StandingJpaEntity entity = standings.findById(id).orElseGet(() -> new StandingJpaEntity(id));
        entity.apply(standing.stars().orElse(null), standing.firstDay().orElse(null), clock.instant());
        standings.saveAndFlush(entity);
        Map<LocalDate, StandingDayJpaEntity> stored = days.findByPlayerIdOrderByGameDay(id).stream()
                .collect(Collectors.toMap(StandingDayJpaEntity::getGameDay, d -> d));
        Set<LocalDate> kept = standing.days().stream().map(StandingDay::gameDay).collect(Collectors.toSet());
        days.deleteAll(stored.values().stream().filter(d -> !kept.contains(d.getGameDay())).toList());
        List<StandingDayJpaEntity> changed = new ArrayList<>();
        for (StandingDay d : standing.days()) {
            StandingDayJpaEntity row = stored.get(d.gameDay());
            if (row == null) {
                changed.add(new StandingDayJpaEntity(id, d.gameDay(), d.structuralProfit(), d.structural()));
            } else if (row.getStructuralProfit() != d.structuralProfit() || row.isStructural() != d.structural()) {
                row.apply(d.structuralProfit(), d.structural());
                changed.add(row);
            }
        }
        days.saveAll(changed);
        days.flush();
    }

    @Override
    public Optional<Standing> find(PlayerId playerId) {
        return standings.findById(playerId.value()).map(this::toDomain);
    }

    @Override
    public List<Standing> withDayBetween(LocalDate from, LocalDate to) {
        List<UUID> ids = standings.playersWithDayBetween(from, to);
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<StandingDay>> byPlayer = new HashMap<>();
        for (StandingDayJpaEntity d : days.findByPlayerIdIn(ids)) {
            byPlayer.computeIfAbsent(d.getPlayerId(), k -> new ArrayList<>()).add(toDomain(d));
        }
        return standings.findAllById(ids).stream()
                .map(s -> Standing.restore(new PlayerId(s.getPlayerId()),
                        byPlayer.getOrDefault(s.getPlayerId(), List.of()), s.getStars(), s.getFirstDay()))
                .toList();
    }

    private Standing toDomain(StandingJpaEntity s) {
        List<StandingDay> stored = days.findByPlayerIdOrderByGameDay(s.getPlayerId()).stream()
                .map(StandingPersistenceAdapter::toDomain).toList();
        return Standing.restore(new PlayerId(s.getPlayerId()), stored, s.getStars(), s.getFirstDay());
    }

    private static StandingDay toDomain(StandingDayJpaEntity d) {
        return new StandingDay(d.getGameDay(), d.getStructuralProfit(), d.isStructural());
    }
}
