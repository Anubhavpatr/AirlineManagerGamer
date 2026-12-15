package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.JudgeForecastsUseCase;
import com.airlinemanager.banking.application.port.out.CreditRatings;
import com.airlinemanager.banking.application.port.out.MarketForecasts;
import com.airlinemanager.banking.application.port.out.StructuralProfits;
import com.airlinemanager.banking.domain.model.CreditRating;
import com.airlinemanager.banking.domain.model.MarketForecast;
import com.airlinemanager.banking.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The results listener's second mini transaction (brief M-b, ADR 0042): judges the player's unjudged forecast whose
 * day has a result or is past. <b>Lock order:</b> the {@code credit_rating} row (insert-if-absent, then
 * {@code PESSIMISTIC_WRITE}), then the forecast rows ({@code PESSIMISTIC_WRITE}); never the player lock or a loan
 * row. A plain read first skips the locks when nothing is due (the common case: every player's every day).
 *
 * <p>{@code actual} = the structural profit of the forecast's own day from the replica; when that day has no result
 * (a later day arrived first, or the day was never settled), the judgement is the worst shortfall ({@code −10},
 * {@code actual} null). Judged once: the domain skips a judged forecast, and the row's
 * {@code UPDATE … WHERE judged_at IS NULL} backstop rolls the transaction back if it ever finds one.
 */
public class JudgeForecastsService implements JudgeForecastsUseCase {

    private final CreditRatings ratings;
    private final MarketForecasts forecasts;
    private final StructuralProfits profits;
    private final Clock clock;

    public JudgeForecastsService(CreditRatings ratings, MarketForecasts forecasts, StructuralProfits profits,
                                 Clock clock) {
        this.ratings = ratings;
        this.forecasts = forecasts;
        this.profits = profits;
        this.clock = clock;
    }

    @Override
    @Transactional
    public int judge(PlayerId playerId, LocalDate gameDay) {
        boolean anyDue = forecasts.findPending(playerId).filter(f -> f.isDueBy(gameDay)).isPresent();
        if (!anyDue) {
            return 0;
        }
        Instant now = clock.instant();
        CreditRating rating = ratings.lockOrCreate(playerId, now);
        List<MarketForecast> due = forecasts.findDueUnjudgedForUpdate(playerId, gameDay);
        int judged = 0;
        for (MarketForecast forecast : due) {
            Long actual = profits.find(playerId, forecast.forecastGameDay()).orElse(null);
            if (rating.judge(forecast, actual, now).isPresent()) {
                if (!forecasts.saveJudgement(forecast)) {
                    throw new IllegalStateException("Forecast of loan " + forecast.loanId() + " was already judged");
                }
                judged++;
            }
        }
        if (judged > 0) {
            ratings.save(rating);
        }
        return judged;
    }
}
