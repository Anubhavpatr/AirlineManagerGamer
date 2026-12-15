package com.airlinemanager.homeview.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

interface HomeResultDaySpringDataRepository extends JpaRepository<HomeResultDayJpaEntity, HomeResultDayJpaEntity.Key> {

    List<HomeResultDayJpaEntity> findByPlayerIdOrderByGameDay(UUID playerId);

    /**
     * Clears the persistence context: rows loaded earlier in the transaction would otherwise stay managed, and saving
     * them again after this bulk delete would insert nothing.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM HomeResultDayJpaEntity d WHERE d.playerId = :playerId")
    void deleteByPlayer(@Param("playerId") UUID playerId);
}
