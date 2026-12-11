package com.airlinemanager.world.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

interface AirportSpringDataRepository extends JpaRepository<AirportJpaEntity, String> {

    List<AirportJpaEntity> findAllByOrderByIataAsc();

    /** {@code pattern} is lower case, wrapped in {@code %}, with {@code \ % _} escaped by {@code \}. */
    @Query("""
            SELECT a FROM AirportJpaEntity a
            WHERE lower(a.name) LIKE :pattern ESCAPE '\\'
               OR lower(a.city) LIKE :pattern ESCAPE '\\'
               OR lower(a.iata) LIKE :pattern ESCAPE '\\'
            ORDER BY a.iata""")
    List<AirportJpaEntity> search(@Param("pattern") String pattern);
}
