package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.CreditRating;
import com.airlinemanager.banking.domain.model.MarketForecast;
import com.airlinemanager.banking.domain.model.Rating;

import java.util.List;

/**
 * A player's credit rating as {@code GET /api/banking/rating} shows it (brief M-d). {@code pending}: the unjudged
 * forecast or {@code null}; {@code judgements}: newest first, at most 10, each with the rating after it.
 */
public record RatingView(Rating rating, int score, long marketOutstanding, MarketForecast pending,
                         List<CreditRating.Judged> judgements) {

    public RatingView {
        judgements = List.copyOf(judgements);
    }
}
