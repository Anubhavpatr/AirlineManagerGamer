package com.airlinemanager.banking.application.port.out;

import com.airlinemanager.banking.domain.model.MarketForecast;
import com.airlinemanager.banking.domain.model.PlayerId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * The judgement side of {@code market_forecast} rows (the rows are inserted with their loan by
 * {@link LoanRepository#insert}).
 */
public interface MarketForecasts {

    /** The player's unjudged forecast, if any (plain read; at most one, partial unique index). */
    Optional<MarketForecast> findPending(PlayerId playerId);

    /**
     * The player's unjudged forecasts with {@code forecast_game_day <= gameDay}, {@code PESSIMISTIC_WRITE}, by loan
     * id. Taken only after the player's {@code credit_rating} row lock (ADR 0042 lock order).
     */
    List<MarketForecast> findDueUnjudgedForUpdate(PlayerId playerId, LocalDate gameDay);

    /**
     * Writes a judgement: {@code UPDATE … WHERE loan_id = ? AND judged_at IS NULL} (the "judged once" backstop).
     *
     * @return {@code false} if the row was already judged (nothing written)
     */
    boolean saveJudgement(MarketForecast forecast);

    /** All of the player's forecasts (plain read, for the rating view). */
    List<MarketForecast> findByPlayer(PlayerId playerId);
}
