package com.airlinemanager.world.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/**
 * JPA mapping of {@code airport}: reference data seeded by migration, read-only. The country is
 * fetched with {@code JOIN FETCH} by every query of {@link AirportSpringDataRepository}.
 */
@Entity
@Immutable
@Table(name = "airport")
class AirportJpaEntity {

    @Id
    @Column(name = "iata", length = 3)
    private String iata;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "city", nullable = false, length = 100)
    private String city;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "country_code", nullable = false)
    private CountryJpaEntity country;

    @Column(name = "latitude", nullable = false)
    private double latitude;

    @Column(name = "longitude", nullable = false)
    private double longitude;

    @Column(name = "runway_meters", nullable = false)
    private int runwayMeters;

    @Column(name = "annual_passengers", nullable = false)
    private long annualPassengers;

    protected AirportJpaEntity() {
    }

    String getIata() { return iata; }
    String getName() { return name; }
    String getCity() { return city; }
    CountryJpaEntity getCountry() { return country; }
    double getLatitude() { return latitude; }
    double getLongitude() { return longitude; }
    int getRunwayMeters() { return runwayMeters; }
    long getAnnualPassengers() { return annualPassengers; }
}
