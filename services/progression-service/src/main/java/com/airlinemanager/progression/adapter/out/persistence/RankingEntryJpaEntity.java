package com.airlinemanager.progression.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.UUID;

/** JPA mapping of {@code ranking_entry}. */
@Entity
@Table(name = "ranking_entry")
@IdClass(RankingEntryJpaEntity.Key.class)
class RankingEntryJpaEntity {

    @Id
    @Column(name = "game_day")
    private LocalDate gameDay;

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "position", nullable = false)
    private int position;

    @Column(name = "previous_position")
    private Integer previousPosition;

    @Column(name = "seven_day_average", nullable = false)
    private long sevenDayAverage;

    @Column(name = "stars", nullable = false)
    private short stars;

    @Column(name = "tier", nullable = false)
    private String tier;

    @Column(name = "published", nullable = false)
    private boolean published;

    protected RankingEntryJpaEntity() {
    }

    RankingEntryJpaEntity(LocalDate gameDay, UUID playerId, int position, Integer previousPosition,
                          long sevenDayAverage, int stars, String tier) {
        this.gameDay = gameDay;
        this.playerId = playerId;
        this.position = position;
        this.previousPosition = previousPosition;
        this.sevenDayAverage = sevenDayAverage;
        this.stars = (short) stars;
        this.tier = tier;
    }

    void markPublished() {
        this.published = true;
    }

    LocalDate getGameDay() { return gameDay; }
    UUID getPlayerId() { return playerId; }
    int getPosition() { return position; }
    Integer getPreviousPosition() { return previousPosition; }
    long getSevenDayAverage() { return sevenDayAverage; }
    int getStars() { return stars; }
    String getTier() { return tier; }
    boolean isPublished() { return published; }

    /** Composite key. */
    record Key(LocalDate gameDay, UUID playerId) implements Serializable {
        Key() {
            this(null, null);
        }
    }
}
