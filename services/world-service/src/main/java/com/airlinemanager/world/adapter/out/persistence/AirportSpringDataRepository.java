package com.airlinemanager.world.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** Every query fetches the airport's country in the same select (no N+1). */
interface AirportSpringDataRepository extends JpaRepository<AirportJpaEntity, String> {

    @Query("SELECT a FROM AirportJpaEntity a JOIN FETCH a.country WHERE a.iata = :iata")
    Optional<AirportJpaEntity> findWithCountry(@Param("iata") String iata);

    @Query("SELECT a FROM AirportJpaEntity a JOIN FETCH a.country ORDER BY a.iata")
    List<AirportJpaEntity> findAllWithCountry();

    /** {@code pattern} is lower case, wrapped in {@code %}, with {@code \ % _} escaped by {@code \}. */
    @Query("""
            SELECT a FROM AirportJpaEntity a JOIN FETCH a.country
            WHERE lower(a.name) LIKE :pattern ESCAPE '\\'
               OR lower(a.city) LIKE :pattern ESCAPE '\\'
               OR lower(a.iata) LIKE :pattern ESCAPE '\\'
            ORDER BY a.iata""")
    List<AirportJpaEntity> search(@Param("pattern") String pattern);

    @Query("""
            SELECT a FROM AirportJpaEntity a JOIN FETCH a.country c
            WHERE c.code = :countryCode
            ORDER BY a.annualPassengers DESC, a.iata""")
    List<AirportJpaEntity> findByCountryWithCountry(@Param("countryCode") String countryCode);

    /** Rows of {@code [countryCode (String), airports (Long)]}. */
    @Query("SELECT a.country.code, COUNT(a) FROM AirportJpaEntity a GROUP BY a.country.code")
    List<Object[]> countByCountryCode();
}
