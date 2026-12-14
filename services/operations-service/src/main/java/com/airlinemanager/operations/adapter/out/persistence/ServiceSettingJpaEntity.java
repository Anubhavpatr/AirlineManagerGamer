package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** JPA mapping of one {@code service_setting_history} row (round 11, V6). Rows are only inserted. */
@Entity
@Table(name = "service_setting_history")
class ServiceSettingJpaEntity {

    @Embeddable
    static class Key implements Serializable {

        @Column(name = "player_id")
        private UUID playerId;

        @Column(name = "service_id")
        private String serviceId;

        @Column(name = "effective_from_game_day")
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
            return o instanceof Key k && Objects.equals(playerId, k.playerId) && Objects.equals(serviceId, k.serviceId)
                    && Objects.equals(effectiveFrom, k.effectiveFrom);
        }

        @Override
        public int hashCode() {
            return Objects.hash(playerId, serviceId, effectiveFrom);
        }
    }

    @EmbeddedId
    private Key key;

    @Column(name = "setting", nullable = false)
    private short setting;

    @Column(name = "changed_at_game", nullable = false)
    private Instant changedAtGame;

    protected ServiceSettingJpaEntity() {
    }

    ServiceSettingJpaEntity(UUID playerId, String serviceId, LocalDate effectiveFrom, int setting, Instant changedAtGame) {
        this.key = new Key(playerId, serviceId, effectiveFrom);
        this.setting = (short) setting;
        this.changedAtGame = changedAtGame;
    }

    UUID getPlayerId() { return key.playerId; }
    String getServiceId() { return key.serviceId; }
    LocalDate getEffectiveFrom() { return key.effectiveFrom; }
    int getSetting() { return setting; }
    Instant getChangedAtGame() { return changedAtGame; }
}
