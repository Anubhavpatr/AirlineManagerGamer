package com.airlinemanager.homeview.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

interface HomeResultDaySpringDataRepository extends JpaRepository<HomeResultDayJpaEntity, HomeResultDayJpaEntity.Key> {

    List<HomeResultDayJpaEntity> findByPlayerIdOrderByGameDay(UUID playerId);

    @Modifying
    @Query("DELETE FROM HomeResultDayJpaEntity d WHERE d.playerId = :playerId")
    void deleteByPlayer(@Param("playerId") UUID playerId);
}
