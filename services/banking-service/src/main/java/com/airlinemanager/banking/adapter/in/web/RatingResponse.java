package com.airlinemanager.banking.adapter.in.web;

import com.airlinemanager.banking.application.port.in.RatingView;
import com.airlinemanager.banking.domain.model.CreditRating;
import com.airlinemanager.banking.domain.model.MarketForecast;

import java.time.LocalDate;
import java.util.List;

/**
 * {@code GET /api/banking/rating} (brief M-d). {@code ratingFloor}: the score where the current rating starts;
 * {@code nextRatingAt}: where the next one starts, {@code null} at {@code AAA}; {@code judgements} newest first,
 * at most 10.
 */
record RatingResponse(String rating, int score, int ratingFloor, Integer nextRatingAt, long marketCapacity,
                      long marketOutstanding, PendingDto pending, List<JudgementDto> judgements) {

    record PendingDto(String loanId, LocalDate forecastGameDay, long forecast) {

        static PendingDto from(MarketForecast f) {
            return f == null ? null : new PendingDto(f.loanId().toString(), f.forecastGameDay(), f.forecast());
        }
    }

    record JudgementDto(String loanId, LocalDate forecastGameDay, long forecast, Long actual, int scoreChange,
                        String ratingAfter) {

        static JudgementDto from(CreditRating.Judged j) {
            MarketForecast f = j.forecast();
            return new JudgementDto(f.loanId().toString(), f.forecastGameDay(), f.forecast(), f.actual().orElse(null),
                    f.scoreChange().orElseThrow(), j.ratingAfter().name());
        }
    }

    static RatingResponse from(RatingView v) {
        return new RatingResponse(v.rating().name(), v.score(), v.rating().floorScore(), v.rating().nextRatingAt(),
                v.rating().marketCapacity(), v.marketOutstanding(), PendingDto.from(v.pending()),
                v.judgements().stream().map(JudgementDto::from).toList());
    }
}
