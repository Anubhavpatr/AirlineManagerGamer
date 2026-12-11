package com.airlinemanager.world.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** JPA mapping of {@code country}: reference data seeded by migration, read-only (ADR 0014). */
@Entity
@Immutable
@Table(name = "country")
class CountryJpaEntity {

    @Id
    @Column(name = "code", length = 2)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "continent", nullable = false, length = 2)
    private String continent;

    protected CountryJpaEntity() {
    }

    String getCode() { return code; }
    String getName() { return name; }
    String getContinent() { return continent; }
}
