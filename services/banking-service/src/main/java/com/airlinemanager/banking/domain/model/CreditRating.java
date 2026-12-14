package com.airlinemanager.banking.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * A player's credit rating (brief M-a, row {@code credit_rating}, ADR 0042): a score 0..69, starting at 25
 * ({@code BB}), rating = {@link Rating#ofScore}. Airline-wide, the same at every bank (source). The score moves
 * only by judging market-loan forecasts ({@link #judge}), each exactly once; judging records the judgement in the
 * forecast row, so the score can always be replayed from the judgements ({@link #history}). Records no events
 * (no new events this round).
 */
public final class CreditRating extends AggregateRoot<PlayerId> {

    public static final String INVALID = "banking.invalid_credit_rating";

    private final PlayerId playerId;
    private int score;
    private Instant updatedAt;

    private CreditRating(PlayerId playerId, int score, Instant updatedAt) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.score = requireScore(score);
        this.updatedAt = Preconditions.requireNonNull(updatedAt, INVALID, "updatedAt is required");
    }

    /** The rating of a player seen for the first time: score {@value MarketRules#START_SCORE}. */
    public static CreditRating start(PlayerId playerId, Instant now) {
        return new CreditRating(playerId, MarketRules.START_SCORE, now);
    }

    public static CreditRating restore(PlayerId playerId, int score, Instant updatedAt) {
        return new CreditRating(playerId, score, updatedAt);
    }

    static int requireScore(int score) {
        Preconditions.require(score >= MarketRules.MIN_SCORE && score <= MarketRules.MAX_SCORE, INVALID,
                "a score is " + MarketRules.MIN_SCORE + ".." + MarketRules.MAX_SCORE);
        return score;
    }

    /** {@code score + change}, clamped to 0..69. */
    public static int clamp(int score, int change) {
        return Math.max(MarketRules.MIN_SCORE, Math.min(MarketRules.MAX_SCORE, score + change));
    }

    /**
     * Judges {@code forecast} against {@code actualOrNull} (the structural profit of its day, {@code null}: the day
     * had no result, the worst shortfall). Once only: an already judged forecast changes nothing.
     *
     * @return the score change, or empty if the forecast was already judged
     */
    public Optional<Integer> judge(MarketForecast forecast, Long actualOrNull, Instant now) {
        Preconditions.requireNonNull(forecast, INVALID, "forecast is required");
        Preconditions.require(forecast.playerId().equals(playerId), INVALID, "a rating judges its own forecasts");
        Preconditions.requireNonNull(now, INVALID, "now is required");
        if (forecast.isJudged()) {
            return Optional.empty();
        }
        int change = ForecastJudgement.scoreChange(forecast.forecast(), actualOrNull);
        forecast.recordJudgement(actualOrNull, change, now);
        score = clamp(score, change);
        updatedAt = now;
        return Optional.of(change);
    }

    /**
     * The judgements of a player with the rating after each, newest first, at most {@code limit}: the score replayed
     * from {@value MarketRules#START_SCORE} over the judged forecasts in judging order (judged at, then loan id).
     */
    public static List<Judged> history(List<MarketForecast> forecasts, int limit) {
        List<MarketForecast> judged = forecasts.stream().filter(MarketForecast::isJudged)
                .sorted(Comparator.comparing((MarketForecast f) -> f.judgedAt().orElseThrow())
                        .thenComparing(f -> f.loanId().value()))
                .toList();
        List<Judged> out = new ArrayList<>(judged.size());
        int s = MarketRules.START_SCORE;
        for (MarketForecast f : judged) {
            s = clamp(s, f.scoreChange().orElseThrow());
            out.add(new Judged(f, Rating.ofScore(s)));
        }
        List<Judged> newestFirst = new ArrayList<>(out.reversed());
        return List.copyOf(newestFirst.subList(0, Math.min(limit, newestFirst.size())));
    }

    /** A judged forecast with the rating it left behind. */
    public record Judged(MarketForecast forecast, Rating ratingAfter) {
    }

    public Rating rating() {
        return Rating.ofScore(score);
    }

    @Override
    public PlayerId id() { return playerId; }
    public PlayerId playerId() { return playerId; }
    public int score() { return score; }
    public Instant updatedAt() { return updatedAt; }
}
