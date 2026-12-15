package com.airlinemanager.fleet.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** JPA mapping of {@code aircraft_model}: reference data seeded by migration, read-only. */
@Entity
@Immutable
@Table(name = "aircraft_model")
class AircraftModelJpaEntity {

    @Id
    @Column(name = "model_id")
    private String modelId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "maker", nullable = false)
    private String maker;

    @Column(name = "range_km", nullable = false)
    private int rangeKm;

    @Column(name = "cruise_kmh", nullable = false)
    private int cruiseKmh;

    @Column(name = "category", nullable = false)
    private short category;

    @Column(name = "cabin_units", nullable = false)
    private int cabinUnits;

    @Column(name = "max_business", nullable = false)
    private int maxBusiness;

    @Column(name = "max_first", nullable = false)
    private int maxFirst;

    @Column(name = "price", nullable = false)
    private long price;

    @Column(name = "check_a_cost", nullable = false)
    private long checkACost;

    @Column(name = "check_d_cost", nullable = false)
    private long checkDCost;

    /** Round 8 (V7): {@code AIR-<modelId>} (a freighter: {@code CRG-<modelId>}) for a gated model, else null. */
    @Column(name = "unlock_research_id")
    private String unlockResearchId;

    /** Round 13 (V9): above 0 for a freighter. */
    @Column(name = "cargo_tonnes", nullable = false)
    private int cargoTonnes;

    protected AircraftModelJpaEntity() {
    }

    String getModelId() { return modelId; }
    String getName() { return name; }
    String getMaker() { return maker; }
    int getRangeKm() { return rangeKm; }
    int getCruiseKmh() { return cruiseKmh; }
    short getCategory() { return category; }
    int getCabinUnits() { return cabinUnits; }
    int getMaxBusiness() { return maxBusiness; }
    int getMaxFirst() { return maxFirst; }
    long getPrice() { return price; }
    long getCheckACost() { return checkACost; }
    long getCheckDCost() { return checkDCost; }
    String getUnlockResearchId() { return unlockResearchId; }
    int getCargoTonnes() { return cargoTonnes; }
}
