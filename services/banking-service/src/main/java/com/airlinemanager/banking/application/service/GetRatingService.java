package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.GetRatingQuery;
import com.airlinemanager.banking.application.port.in.RatingView;
import com.airlinemanager.banking.application.port.out.CreditRatings;
import com.airlinemanager.banking.application.port.out.LoanRepository;
import com.airlinemanager.banking.application.port.out.MarketForecasts;
import com.airlinemanager.banking.domain.model.CreditRating;
import com.airlinemanager.banking.domain.model.MarketForecast;
import com.airlinemanager.banking.domain.model.MarketStanding;
import com.airlinemanager.banking.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

/** Plain reads: the rating (score 25 for a player never seen, no row created), outstanding, forecasts. */
public class GetRatingService implements GetRatingQuery {

    private final CreditRatings ratings;
    private final MarketForecasts forecasts;
    private final LoanRepository loans;
    private final Clock clock;

    public GetRatingService(CreditRatings ratings, MarketForecasts forecasts, LoanRepository loans, Clock clock) {
        this.ratings = ratings;
        this.forecasts = forecasts;
        this.loans = loans;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public RatingView rating(PlayerId playerId) {
        CreditRating rating = ratings.find(playerId).orElseGet(() -> CreditRating.start(playerId, clock.instant()));
        List<MarketForecast> all = forecasts.findByPlayer(playerId);
        MarketForecast pending = all.stream().filter(f -> !f.isJudged()).findFirst().orElse(null);
        return new RatingView(rating.rating(), rating.score(),
                MarketStanding.marketOutstanding(loans.findByPlayer(playerId)), pending,
                CreditRating.history(all, MAX_JUDGEMENTS));
    }
}
