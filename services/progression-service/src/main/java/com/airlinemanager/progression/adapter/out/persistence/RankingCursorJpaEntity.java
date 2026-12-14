package com.airlinemanager.progression.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

/** JPA mapping of the single {@code ranking_cursor} row (id 1, inserted by V1). */
@Entity
@Table(name = "ranking_cursor")
class RankingCursorJpaEntity {

    static final short ID = 1;

    @Id
    @Column(name = "id")
    private short id;

    @Column(name = "last_built")
    private LocalDate lastBuilt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RankingCursorJpaEntity() {
    }

    void advance(LocalDate builtDay, Instant now) {
        this.lastBuilt = builtDay;
        this.updatedAt = now;
    }

    LocalDate getLastBuilt() { return lastBuilt; }
}
