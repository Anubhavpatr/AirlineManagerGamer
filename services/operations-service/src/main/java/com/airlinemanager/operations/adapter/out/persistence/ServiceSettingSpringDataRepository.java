package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

interface ServiceSettingSpringDataRepository extends JpaRepository<ServiceSettingJpaEntity, ServiceSettingJpaEntity.Key> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ServiceSettingJpaEntity s WHERE s.key.playerId = :playerId AND s.key.serviceId = :serviceId"
            + " ORDER BY s.key.effectiveFrom DESC")
    List<ServiceSettingJpaEntity> findNewestForUpdate(@Param("playerId") UUID playerId,
                                                      @Param("serviceId") String serviceId, Pageable page);

    /** Each service's newest row. */
    @Query(value = "SELECT DISTINCT ON (service_id) * FROM service_setting_history WHERE player_id = :playerId"
            + " ORDER BY service_id, effective_from_game_day DESC", nativeQuery = true)
    List<ServiceSettingJpaEntity> findNewestPerService(@Param("playerId") UUID playerId);

    /** Each service's row in force on {@code day}: the newest with {@code effective_from_game_day <= day}. */
    @Query(value = "SELECT DISTINCT ON (service_id) * FROM service_setting_history WHERE player_id = :playerId"
            + " AND effective_from_game_day <= :day ORDER BY service_id, effective_from_game_day DESC", nativeQuery = true)
    List<ServiceSettingJpaEntity> findInForceOn(@Param("playerId") UUID playerId, @Param("day") LocalDate day);
}
