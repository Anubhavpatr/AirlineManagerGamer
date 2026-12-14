package com.airlinemanager.homeview.adapter.out.persistence;

import com.airlinemanager.homeview.application.port.out.HomeStandingRepository;
import com.airlinemanager.homeview.domain.model.HomeStanding;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** The standing block in {@code home_standing} and {@code home_rank_position}, locked per player (ADR 0031). */
@Repository
class HomeStandingPersistenceAdapter implements HomeStandingRepository {

    static final String PROJECTION_LOCK_NAMESPACE = "home.standing";

    private final HomeStandingSpringDataRepositories.Standings standings;
    private final HomeStandingSpringDataRepositories.Positions positions;
    private final EntityManager entityManager;

    HomeStandingPersistenceAdapter(HomeStandingSpringDataRepositories.Standings standings,
                                   HomeStandingSpringDataRepositories.Positions positions,
                                   EntityManager entityManager) {
        this.standings = standings;
        this.positions = positions;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<HomeStanding> findById(PlayerId playerId) {
        return standings.findById(playerId.value()).map(e -> HomeStanding.restore(playerId, e.getStars(), e.getTier(),
                e.getSevenDayAverage(), e.getGameDay(), e.getStarsEventAt(), e.getPosition(), e.getPlayers(),
                e.getRankGameDay(), e.getRankEventAt(),
                positions.findByPlayerIdOrderByGameDay(playerId.value()).stream()
                        .map(p -> new HomeStanding.RankPosition(p.getGameDay(), p.getPosition(), p.getEventAt()))
                        .toList()));
    }

    @Override
    public void lockForProjection(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager,
                AdvisoryLocks.key(PROJECTION_LOCK_NAMESPACE, playerId.toString()));
    }

    @Override
    public void save(HomeStanding s) {
        UUID id = s.playerId().value();
        HomeStandingJpaEntity entity = standings.findById(id).orElseGet(() -> new HomeStandingJpaEntity(id));
        entity.apply(s.stars(), s.tier(), s.sevenDayAverage(), s.gameDay().orElseThrow(),
                s.starsEventAt().orElse(null), s.position().orElse(null), s.players().orElse(null),
                s.rankGameDay().orElse(null), s.rankEventAt().orElse(null));
        standings.saveAndFlush(entity);
        positions.deleteByPlayer(id);
        positions.flush();
        positions.saveAllAndFlush(s.positions().stream()
                .map(p -> new HomeRankPositionJpaEntity(id, p.gameDay(), p.position(), p.eventAt())).toList());
    }
}
