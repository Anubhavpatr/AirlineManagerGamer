package com.airlinemanager.progression.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code characteristic_points}. No {@code @Version} (ADR 0001). */
@Entity
@Table(name = "characteristic_points")
class CharacteristicPointsJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "unallocated", nullable = false)
    private long unallocated;

    @Column(name = "value_for_money", nullable = false)
    private short valueForMoney;

    @Column(name = "comfort", nullable = false)
    private short comfort;

    @Column(name = "reliability", nullable = false)
    private short reliability;

    @Column(name = "onboard_experience", nullable = false)
    private short onboardExperience;

    @Column(name = "extras", nullable = false)
    private short extras;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CharacteristicPointsJpaEntity() {
    }

    CharacteristicPointsJpaEntity(UUID playerId) {
        this.playerId = playerId;
    }

    void apply(long unallocated, int valueForMoney, int comfort, int reliability, int onboardExperience, int extras,
               Instant updatedAt) {
        this.unallocated = unallocated;
        this.valueForMoney = (short) valueForMoney;
        this.comfort = (short) comfort;
        this.reliability = (short) reliability;
        this.onboardExperience = (short) onboardExperience;
        this.extras = (short) extras;
        this.updatedAt = updatedAt;
    }

    UUID getPlayerId() { return playerId; }
    long getUnallocated() { return unallocated; }
    int getValueForMoney() { return valueForMoney; }
    int getComfort() { return comfort; }
    int getReliability() { return reliability; }
    int getOnboardExperience() { return onboardExperience; }
    int getExtras() { return extras; }
}
