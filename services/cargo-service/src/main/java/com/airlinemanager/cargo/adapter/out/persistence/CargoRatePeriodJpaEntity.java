package com.airlinemanager.cargo.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** JPA mapping of {@code cargo_rate_history}, primary key {@code (route_id, effective_from_game_day)}. Append-only. */
@Entity
@Table(name = "cargo_rate_history")
@IdClass(CargoRatePeriodJpaEntity.Key.class)
class CargoRatePeriodJpaEntity {

    @Id
    @Column(name = "route_id")
    private UUID routeId;

    @Id
    @Column(name = "effective_from_game_day")
    private LocalDate effectiveFrom;

    @Column(name = "rate", nullable = false)
    private long rate;

    protected CargoRatePeriodJpaEntity() {
    }

    CargoRatePeriodJpaEntity(UUID routeId, LocalDate effectiveFrom, long rate) {
        this.routeId = routeId;
        this.effectiveFrom = effectiveFrom;
        this.rate = rate;
    }

    UUID getRouteId() { return routeId; }
    LocalDate getEffectiveFrom() { return effectiveFrom; }
    long getRate() { return rate; }

    /** The composite key {@code (route_id, effective_from_game_day)}. */
    static class Key implements Serializable {

        private UUID routeId;
        private LocalDate effectiveFrom;

        protected Key() {
        }

        Key(UUID routeId, LocalDate effectiveFrom) {
            this.routeId = routeId;
            this.effectiveFrom = effectiveFrom;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(routeId, k.routeId)
                    && Objects.equals(effectiveFrom, k.effectiveFrom);
        }

        @Override
        public int hashCode() {
            return Objects.hash(routeId, effectiveFrom);
        }
    }
}
