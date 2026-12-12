package com.airlinemanager.network.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * An airport's market snapshot as columns, embedded twice in {@code route_audit} (origin and
 * destination, prefixed through attribute overrides).
 */
@Embeddable
class AirportMarketColumns {

    @Column(name = "iata", nullable = false, length = 3, updatable = false)
    private String iata;

    @Column(name = "lat", nullable = false, updatable = false)
    private double lat;

    @Column(name = "lon", nullable = false, updatable = false)
    private double lon;

    @Column(name = "runway_category", nullable = false, updatable = false)
    private int runwayCategory;

    @Column(name = "annual_passengers", nullable = false, updatable = false)
    private long annualPassengers;

    @Column(name = "traffic_stars", nullable = false, updatable = false)
    private int trafficStars;

    @Column(name = "tax_per_flight", nullable = false, updatable = false)
    private long taxPerFlight;

    protected AirportMarketColumns() {
    }

    AirportMarketColumns(String iata, double lat, double lon, int runwayCategory, long annualPassengers,
                         int trafficStars, long taxPerFlight) {
        this.iata = iata;
        this.lat = lat;
        this.lon = lon;
        this.runwayCategory = runwayCategory;
        this.annualPassengers = annualPassengers;
        this.trafficStars = trafficStars;
        this.taxPerFlight = taxPerFlight;
    }

    String getIata() { return iata; }
    double getLat() { return lat; }
    double getLon() { return lon; }
    int getRunwayCategory() { return runwayCategory; }
    long getAnnualPassengers() { return annualPassengers; }
    int getTrafficStars() { return trafficStars; }
    long getTaxPerFlight() { return taxPerFlight; }
}
