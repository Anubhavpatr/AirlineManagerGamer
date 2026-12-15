package com.airlinemanager.banking.domain.model;

import com.airlinemanager.banking.domain.exception.InvalidForecastException;
import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * The forecast of a market loan (brief M-b, row {@code market_forecast}): the player's structural profit for game
 * day {@code forecastGameDay} ({@code today + 8} when the loan was taken). Two writers with disjoint columns
 * (ADR 0042): the {@link Loan} inserts it with the new loan (write-once: loan, player, day, forecast); the
 * {@link CreditRating} judges it exactly once ({@code actual}, {@code scoreChange}, {@code judgedAt}).
 * {@code actual} is {@code null} after a judgement when the day had no result.
 */
public final class MarketForecast {

    public static final String INVALID = "banking.invalid_market_forecast";

    private final LoanId loanId;
    private final PlayerId playerId;
    private final LocalDate forecastGameDay;
    private final long forecast;
    private Long actual;
    private Integer scoreChange;
    private Instant judgedAt;

    private MarketForecast(LoanId loanId, PlayerId playerId, LocalDate forecastGameDay, long forecast, Long actual,
                           Integer scoreChange, Instant judgedAt) {
        this.loanId = Preconditions.requireNonNull(loanId, INVALID, "loanId is required");
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.forecastGameDay = Preconditions.requireNonNull(forecastGameDay, INVALID, "forecastGameDay is required");
        Preconditions.require((judgedAt == null) == (scoreChange == null), INVALID,
                "a judgement has a score change and a time");
        Preconditions.require(judgedAt != null || actual == null, INVALID, "only a judged forecast has an actual");
        this.forecast = forecast;
        this.actual = actual;
        this.scoreChange = scoreChange;
        this.judgedAt = judgedAt;
    }

    /** A new, unjudged forecast. @throws InvalidForecastException {@code banking.invalid_forecast} */
    public static MarketForecast open(LoanId loanId, PlayerId playerId, LocalDate forecastGameDay, Long forecast) {
        return new MarketForecast(loanId, playerId, forecastGameDay, requireValid(forecast), null, null, null);
    }

    public static MarketForecast restore(LoanId loanId, PlayerId playerId, LocalDate forecastGameDay, long forecast,
                                         Long actual, Integer scoreChange, Instant judgedAt) {
        return new MarketForecast(loanId, playerId, forecastGameDay, forecast, actual, scoreChange, judgedAt);
    }

    /**
     * A forecast is a whole number of CASH, present, of magnitude at most {@link MarketRules#MAX_FORECAST_ABS}.
     *
     * @throws InvalidForecastException {@code banking.invalid_forecast}
     */
    public static long requireValid(Long forecast) {
        if (forecast == null) {
            throw new InvalidForecastException("A market loan needs a forecast");
        }
        if (Math.abs(forecast) > MarketRules.MAX_FORECAST_ABS) {
            throw new InvalidForecastException("A forecast is at most " + MarketRules.MAX_FORECAST_ABS
                    + " in magnitude, not " + forecast);
        }
        return forecast;
    }

    /** Called only by {@link CreditRating#judge}: records the judgement once. */
    void recordJudgement(Long actualOrNull, int change, Instant now) {
        Preconditions.require(judgedAt == null, INVALID, "a forecast is judged once");
        this.actual = actualOrNull;
        this.scoreChange = change;
        this.judgedAt = Preconditions.requireNonNull(now, INVALID, "now is required");
    }

    public boolean isJudged() {
        return judgedAt != null;
    }

    /** Due for judging once the result of {@code gameDay} (its own day or a later one) is known. */
    public boolean isDueBy(LocalDate gameDay) {
        return !forecastGameDay.isAfter(gameDay);
    }

    public LoanId loanId() { return loanId; }
    public PlayerId playerId() { return playerId; }
    public LocalDate forecastGameDay() { return forecastGameDay; }
    public long forecast() { return forecast; }
    public Optional<Long> actual() { return Optional.ofNullable(actual); }
    public Optional<Integer> scoreChange() { return Optional.ofNullable(scoreChange); }
    public Optional<Instant> judgedAt() { return Optional.ofNullable(judgedAt); }

    @Override
    public boolean equals(Object o) {
        return o instanceof MarketForecast other && loanId.equals(other.loanId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(loanId);
    }
}
