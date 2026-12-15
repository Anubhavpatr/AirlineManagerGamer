package com.airlinemanager.cargo.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface FreighterSegmentSpringDataRepository extends JpaRepository<FreighterSegmentJpaEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM FreighterSegmentJpaEntity f WHERE f.aircraftId = :aircraftId AND f.toGame IS NULL")
    Optional<FreighterSegmentJpaEntity> findOpenForUpdate(@Param("aircraftId") UUID aircraftId);

    @Query("SELECT f FROM FreighterSegmentJpaEntity f WHERE f.playerId = :playerId AND f.fromGame < :toGame"
            + " AND (f.toGame IS NULL OR f.toGame > :fromGame) ORDER BY f.fromGame, f.segmentId")
    List<FreighterSegmentJpaEntity> findByPlayerOverlapping(@Param("playerId") UUID playerId,
                                                            @Param("fromGame") Instant fromGame,
                                                            @Param("toGame") Instant toGame);

    @Query("SELECT f FROM FreighterSegmentJpaEntity f WHERE f.playerId = :playerId AND f.toGame IS NULL")
    List<FreighterSegmentJpaEntity> findOpenByPlayer(@Param("playerId") UUID playerId);

    @Query("SELECT f FROM FreighterSegmentJpaEntity f WHERE f.routeId = :routeId AND f.toGame IS NULL")
    List<FreighterSegmentJpaEntity> findOpenByRoute(@Param("routeId") UUID routeId);
}
