package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface FlownAircraftSpringDataRepository extends JpaRepository<FlownAircraftJpaEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM FlownAircraftJpaEntity f WHERE f.aircraftId = :aircraftId AND f.toGame IS NULL")
    Optional<FlownAircraftJpaEntity> findOpenForUpdate(@Param("aircraftId") UUID aircraftId);

    @Query("SELECT f FROM FlownAircraftJpaEntity f WHERE f.playerId = :playerId AND f.fromGame < :toGame"
            + " AND (f.toGame IS NULL OR f.toGame > :fromGame) ORDER BY f.fromGame, f.segmentId")
    List<FlownAircraftJpaEntity> findByPlayerOverlapping(@Param("playerId") UUID playerId,
                                                         @Param("fromGame") Instant fromGame,
                                                         @Param("toGame") Instant toGame);

    @Query("SELECT f FROM FlownAircraftJpaEntity f WHERE f.routeId = :routeId AND f.toGame IS NULL"
            + " ORDER BY f.fromGame, f.segmentId")
    List<FlownAircraftJpaEntity> findOpenByRoute(@Param("routeId") UUID routeId);
}
