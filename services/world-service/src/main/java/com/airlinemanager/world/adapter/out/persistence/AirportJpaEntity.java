package com.airlinemanager.world.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** JPA mapping of {@code airport}: reference data seeded by migration, read-only. */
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

    @Column(name = "country_code", nullable = false, length = 2)
    private String countryCode;

    @Column(name = "latitude", nullable = false)
    private double latitude;

    @Column(name = "longitude", nullable = false)
    private double longitude;

    @Column(name = "runway_meters", nullable = false)
    private int runwayMeters;

    protected AirportJpaEntity() {
    }

    String getIata() { return iata; }
    String getName() { return name; }
    String getCity() { return city; }
    String getCountryCode() { return countryCode; }
    double getLatitude() { return latitude; }
    double getLongitude() { return longitude; }
    int getRunwayMeters() { return runwayMeters; }
}
