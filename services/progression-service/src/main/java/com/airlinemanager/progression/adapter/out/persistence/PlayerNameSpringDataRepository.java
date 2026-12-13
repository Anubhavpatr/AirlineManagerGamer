package com.airlinemanager.progression.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

interface PlayerNameSpringDataRepository extends JpaRepository<PlayerNameJpaEntity, UUID> {

    /** One statement: insert, or replace when this event is newer (a compare-and-set, ADR 0019 R1). */
    @Modifying
    @Query(value = "INSERT INTO player_name (player_id, display_name, event_at, updated_at)"
            + " VALUES (:playerId, :displayName, :eventAt, :now) ON CONFLICT (player_id) DO UPDATE"
            + " SET display_name = EXCLUDED.display_name, event_at = EXCLUDED.event_at, updated_at = EXCLUDED.updated_at"
            + " WHERE player_name.event_at <= EXCLUDED.event_at", nativeQuery = true)
    int upsertIfNewer(@Param("playerId") UUID playerId, @Param("displayName") String displayName,
                      @Param("eventAt") Instant eventAt, @Param("now") Instant now);
}
