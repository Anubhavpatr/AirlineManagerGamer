package com.airlinemanager.banking.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * JPA mapping of {@code market_forecast} (round 12, ADR 0042). Inserted with its loan; the judgement columns are
 * written only by {@link MarketForecastSpringDataRepository#saveJudgement} ({@code WHERE judged_at IS NULL}).
 */
@Entity
@Table(name = "market_forecast")
class MarketForecastJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "loan_id")
    private UUID loanId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "forecast_game_day", nullable = false)
    private LocalDate forecastGameDay;

    @Column(name = "forecast", nullable = false)
    private long forecast;

    @Column(name = "actual")
    private Long actual;

    @Column(name = "score_change")
    private Integer scoreChange;

    @Column(name = "judged_at")
    private Instant judgedAt;

    @Transient
    private boolean isNew;

    protected MarketForecastJpaEntity() {
    }

    static MarketForecastJpaEntity newRow(UUID loanId, UUID playerId, LocalDate forecastGameDay, long forecast) {
        MarketForecastJpaEntity e = new MarketForecastJpaEntity();
        e.loanId = loanId;
        e.playerId = playerId;
        e.forecastGameDay = forecastGameDay;
        e.forecast = forecast;
        e.isNew = true;
        return e;
    }

    @Override
    public UUID getId() { return loanId; }

    @Override
    public boolean isNew() { return isNew; }

    UUID getPlayerId() { return playerId; }
    LocalDate getForecastGameDay() { return forecastGameDay; }
    long getForecast() { return forecast; }
    Long getActual() { return actual; }
    Integer getScoreChange() { return scoreChange; }
    Instant getJudgedAt() { return judgedAt; }
}
