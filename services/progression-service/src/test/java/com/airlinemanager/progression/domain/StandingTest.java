package com.airlinemanager.progression.domain;

import com.airlinemanager.progression.domain.event.StarsChanged;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.StandingDay;
import com.airlinemanager.progression.domain.model.Standing;
import com.airlinemanager.progression.domain.model.StarRules;
import com.airlinemanager.progression.domain.model.Tier;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Round 9 brief, A: {@code Standing.recordDay}. */
class StandingTest {

    static final LocalDate D = LocalDate.parse("2026-12-20");
    static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    final StarRules rules = StarRules.defaults();
    final PlayerId player = new PlayerId(UUID.randomUUID());
    final Standing standing = Standing.start(player);

    Standing.Outcome record(int offset, long profit, boolean structural) {
        return standing.recordDay(D.plusDays(offset), profit, structural, rules, NOW);
    }

    @Test
    void theFirstDayPublishesStarsChangedWithoutPreviousStars() {
        assertThat(record(0, 7_000, true)).isEqualTo(Standing.Outcome.RECORDED);
        assertThat(standing.pullDomainEvents()).singleElement().isInstanceOfSatisfying(StarsChanged.class, e -> {
            assertThat(e.previousStars()).isNull();
            assertThat(e.stars()).isZero(); // 7,000 / 7 = 1,000
            assertThat(e.tier()).isEqualTo(Tier.NONE);
            assertThat(e.sevenDayAverage()).isEqualTo(1_000);
            assertThat(e.gameDay()).isEqualTo(D);
            assertThat(e.playerId()).isEqualTo(player);
            assertThat(e.occurredAt()).isEqualTo(NOW);
        });
        assertThat(standing.firstDay()).contains(D);
        assertThat(standing.stars()).contains(0);
    }

    @Test
    void starsRiseOnlyOnALevelChangeAndAreLostWhenTheAverageFalls() {
        record(0, 35_000, true); // avg 5,000 → 1 star
        standing.pullDomainEvents();
        record(1, 0, true); // avg 5,000 still
        assertThat(standing.pullDomainEvents()).isEmpty();
        record(2, 105_000, true); // avg 20,000 → 2 stars
        assertThat(standing.pullDomainEvents()).singleElement().isInstanceOfSatisfying(StarsChanged.class, e -> {
            assertThat(e.previousStars()).isEqualTo(1);
            assertThat(e.stars()).isEqualTo(2);
            assertThat(e.tier()).isEqualTo(Tier.REGIONAL);
        });
        record(3, -140_001, true); // sum −1 → avg −1 → 0 stars
        assertThat(standing.pullDomainEvents()).singleElement().isInstanceOfSatisfying(StarsChanged.class, e -> {
            assertThat(e.previousStars()).isEqualTo(2);
            assertThat(e.stars()).isZero();
            assertThat(e.sevenDayAverage()).isEqualTo(-1);
        });
    }

    @Test
    void aDayIsRecordedOnceUnlessAStructuralValueReplacesADerivedOne() {
        record(0, 10_000, false);
        assertThat(record(0, 50_000, false)).isEqualTo(Standing.Outcome.DUPLICATE_DAY);
        assertThat(record(0, 9_000, true)).isEqualTo(Standing.Outcome.REPLACED);
        assertThat(record(0, 1, true)).isEqualTo(Standing.Outcome.DUPLICATE_DAY);
        assertThat(record(0, 1, false)).isEqualTo(Standing.Outcome.DUPLICATE_DAY);
        assertThat(standing.days()).containsExactly(new StandingDay(D, 9_000, true));
    }

    @Test
    void fourteenDaysAreKeptAndOlderDaysIgnored() {
        for (int i = 0; i < 20; i++) {
            record(i, 1_000, true);
        }
        assertThat(standing.days()).hasSize(14);
        assertThat(standing.days().get(0).gameDay()).isEqualTo(D.plusDays(6));
        assertThat(record(5, 1, true)).isEqualTo(Standing.Outcome.TOO_OLD); // 19 − 14 = 5: outside
        assertThat(record(6, 1, true)).isEqualTo(Standing.Outcome.DUPLICATE_DAY);
        assertThat(standing.firstDay()).contains(D);
    }

    @Test
    void aLateDayInsideTheWindowCountsAndMovesTheFirstDayBack() {
        record(0, 0, true);
        assertThat(record(-3, 70_000, true)).isEqualTo(Standing.Outcome.RECORDED);
        assertThat(standing.sevenDayAverage()).isEqualTo(10_000);
        assertThat(standing.newestDay()).contains(D);
        assertThat(standing.firstDay()).contains(D.minusDays(3));
        assertThat(standing.starsOrZero()).isEqualTo(1);
    }

    @Test
    void aNewerDayFarAheadTrimsTheWindow() {
        record(0, 70_000, true);
        record(30, 0, true);
        assertThat(standing.days()).extracting(StandingDay::gameDay).containsExactly(D.plusDays(30));
        assertThat(standing.starsOrZero()).isZero();
    }
}
