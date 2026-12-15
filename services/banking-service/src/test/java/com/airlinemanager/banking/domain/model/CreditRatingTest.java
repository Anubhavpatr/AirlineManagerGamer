package com.airlinemanager.banking.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Brief M-a: rating index, floors, capacity and rate adjustment per rating, the score clamp, judged once. */
class CreditRatingTest {

    static final PlayerId PLAYER = PlayerId.of("33333333-3333-3333-3333-333333333333");
    static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");
    static final LocalDate DAY = LocalDate.of(2031, 1, 9);

    @ParameterizedTest(name = "score {0} -> {1}")
    @CsvSource({"0, C", "9, C", "10, B", "19, B", "20, BB", "25, BB", "29, BB", "30, BBB", "39, BBB", "40, A",
            "49, A", "50, AA", "59, AA", "60, AAA", "69, AAA"})
    void ratingIndexIsTheScoreOverTen(int score, Rating rating) {
        assertThat(Rating.ofScore(score)).isEqualTo(rating);
    }

    @Test
    void scoresOutsideTheRangeAreRefused() {
        assertThatThrownBy(() -> Rating.ofScore(-1)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Rating.ofScore(70)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> CreditRating.restore(PLAYER, 70, NOW)).isInstanceOf(InvariantViolationException.class);
    }

    @ParameterizedTest(name = "{0}: capacity {1}, adjustment {2}, floor {3}, next {4}")
    @CsvSource({
            "C, 0, 200, 0, 10",
            "B, 250000, 200, 10, 20",
            "BB, 500000, 100, 20, 30",
            "BBB, 1000000, 0, 30, 40",
            "A, 1500000, -50, 40, 50",
            "AA, 2500000, -100, 50, 60",
            "AAA, 4000000, -150, 60, "
    })
    void capacityAdjustmentAndScoreBand(Rating rating, long capacity, int adjustment, int floor, Integer next) {
        assertThat(rating.marketCapacity()).isEqualTo(capacity);
        assertThat(rating.rateAdjustmentBp()).isEqualTo(adjustment);
        assertThat(rating.floorScore()).isEqualTo(floor);
        assertThat(rating.nextRatingAt()).isEqualTo(next);
    }

    @Test
    void aNewPlayerStartsAtTwentyFiveBB() {
        CreditRating r = CreditRating.start(PLAYER, NOW);
        assertThat(r.score()).isEqualTo(25);
        assertThat(r.rating()).isEqualTo(Rating.BB);
    }

    @Test
    void theScoreIsClamped() {
        assertThat(CreditRating.clamp(67, 4)).isEqualTo(69);
        assertThat(CreditRating.clamp(69, 4)).isEqualTo(69);
        assertThat(CreditRating.clamp(5, -10)).isZero();
        assertThat(CreditRating.clamp(0, -2)).isZero();
        CreditRating top = CreditRating.restore(PLAYER, 68, NOW);
        top.judge(forecast(100_000), 100_000L, NOW);
        assertThat(top.score()).isEqualTo(69);
        CreditRating bottom = CreditRating.restore(PLAYER, 3, NOW);
        bottom.judge(forecast(100_000), null, NOW);
        assertThat(bottom.score()).isZero();
        assertThat(bottom.rating()).isEqualTo(Rating.C);
    }

    @Test
    void aForecastIsJudgedOnce() {
        CreditRating r = CreditRating.start(PLAYER, NOW);
        MarketForecast f = forecast(100_000);
        assertThat(r.judge(f, 95_000L, NOW)).contains(-2);
        assertThat(r.judge(f, 100_000L, NOW.plusSeconds(1))).isEmpty();
        assertThat(r.score()).isEqualTo(23);
        assertThat(f.actual()).contains(95_000L);
        assertThat(f.scoreChange()).contains(-2);
        assertThat(f.judgedAt()).contains(NOW);
    }

    @Test
    void aMissingResultLeavesTheActualNull() {
        CreditRating r = CreditRating.start(PLAYER, NOW);
        MarketForecast f = forecast(100_000);
        assertThat(r.judge(f, null, NOW)).contains(-10);
        assertThat(f.actual()).isEmpty();
        assertThat(f.isJudged()).isTrue();
        assertThat(r.rating()).isEqualTo(Rating.B);
    }

    @Test
    void aRatingJudgesOnlyItsOwnPlayersForecasts() {
        MarketForecast other = MarketForecast.open(LoanId.newId(), PlayerId.of(UUID.randomUUID().toString()), DAY,
                1L);
        assertThatThrownBy(() -> CreditRating.start(PLAYER, NOW).judge(other, 1L, NOW))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void historyReplaysTheScoreNewestFirst() {
        MarketForecast first = judged(100_000, null, -10, NOW);           // 25 -> 15 B
        MarketForecast second = judged(100_000, 100_000L, 4, NOW.plusSeconds(60)); // 15 -> 19 B
        MarketForecast third = judged(100_000, 100_000L, 4, NOW.plusSeconds(120)); // 19 -> 23 BB
        MarketForecast open = forecast(5);
        List<CreditRating.Judged> history = CreditRating.history(List.of(second, open, third, first), 10);
        assertThat(history).extracting(j -> j.forecast().loanId()).containsExactly(third.loanId(), second.loanId(),
                first.loanId());
        assertThat(history).extracting(CreditRating.Judged::ratingAfter).containsExactly(Rating.BB, Rating.B, Rating.B);
        assertThat(CreditRating.history(List.of(first, second, third), 2)).hasSize(2);
    }

    static MarketForecast forecast(long f) {
        return MarketForecast.open(LoanId.newId(), PLAYER, DAY, f);
    }

    static MarketForecast judged(long f, Long actual, int change, Instant at) {
        return MarketForecast.restore(LoanId.newId(), PLAYER, DAY, f, actual, change, at);
    }
}
