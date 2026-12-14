package com.airlinemanager.homeview.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** JPA mapping of {@code home_standing} (ADR 0031). No {@code @Version} (ADR 0001). */
@Entity
@Table(name = "home_standing")
class HomeStandingJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "stars", nullable = false)
    private short stars;

    @Column(name = "tier", nullable = false)
    private String tier;

    @Column(name = "seven_day_average", nullable = false)
    private long sevenDayAverage;

    @Column(name = "game_day", nullable = false)
    private LocalDate gameDay;

    @Column(name = "stars_event_at")
    private Instant starsEventAt;

    @Column(name = "position")
    private Integer position;

    @Column(name = "players")
    private Integer players;

    @Column(name = "rank_game_day")
    private LocalDate rankGameDay;

    @Column(name = "rank_event_at")
    private Instant rankEventAt;

    protected HomeStandingJpaEntity() {
    }

    HomeStandingJpaEntity(UUID playerId) {
        this.playerId = playerId;
    }

    void apply(int stars, String tier, long sevenDayAverage, LocalDate gameDay, Instant starsEventAt, Integer position,
               Integer players, LocalDate rankGameDay, Instant rankEventAt) {
        this.stars = (short) stars;
        this.tier = tier;
        this.sevenDayAverage = sevenDayAverage;
        this.gameDay = gameDay;
        this.starsEventAt = starsEventAt;
        this.position = position;
        this.players = players;
        this.rankGameDay = rankGameDay;
        this.rankEventAt = rankEventAt;
    }

    int getStars() { return stars; }
    String getTier() { return tier; }
    long getSevenDayAverage() { return sevenDayAverage; }
    LocalDate getGameDay() { return gameDay; }
    Instant getStarsEventAt() { return starsEventAt; }
    Integer getPosition() { return position; }
    Integer getPlayers() { return players; }
    LocalDate getRankGameDay() { return rankGameDay; }
    Instant getRankEventAt() { return rankEventAt; }
}
