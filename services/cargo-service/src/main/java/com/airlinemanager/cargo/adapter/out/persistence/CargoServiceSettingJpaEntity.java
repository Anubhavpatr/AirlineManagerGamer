package com.airlinemanager.cargo.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * JPA mapping of {@code cargo_service_setting}, primary key {@code (player_id, service_id, effective_from_game_day)}.
 * Append-only.
 */
@Entity
@Table(name = "cargo_service_setting")
@IdClass(CargoServiceSettingJpaEntity.Key.class)
class CargoServiceSettingJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Id
    @Column(name = "service_id")
    private String serviceId;

    @Id
    @Column(name = "effective_from_game_day")
    private LocalDate effectiveFrom;

    @Column(name = "setting", nullable = false)
    private int setting;

    @Column(name = "changed_at_game", nullable = false)
    private Instant changedAtGame;

    protected CargoServiceSettingJpaEntity() {
    }

    CargoServiceSettingJpaEntity(Key key, int setting, Instant changedAtGame) {
        this.playerId = key.playerId;
        this.serviceId = key.serviceId;
        this.effectiveFrom = key.effectiveFrom;
        this.setting = setting;
        this.changedAtGame = changedAtGame;
    }

    String getServiceId() { return serviceId; }
    LocalDate getEffectiveFrom() { return effectiveFrom; }
    int getSetting() { return setting; }
    Instant getChangedAtGame() { return changedAtGame; }

    /** The composite key {@code (player_id, service_id, effective_from_game_day)}. */
    static class Key implements Serializable {

        private UUID playerId;
        private String serviceId;
        private LocalDate effectiveFrom;

        protected Key() {
        }

        Key(UUID playerId, String serviceId, LocalDate effectiveFrom) {
            this.playerId = playerId;
            this.serviceId = serviceId;
            this.effectiveFrom = effectiveFrom;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(playerId, k.playerId)
                    && Objects.equals(serviceId, k.serviceId) && Objects.equals(effectiveFrom, k.effectiveFrom);
        }

        @Override
        public int hashCode() {
            return Objects.hash(playerId, serviceId, effectiveFrom);
        }
    }
}
