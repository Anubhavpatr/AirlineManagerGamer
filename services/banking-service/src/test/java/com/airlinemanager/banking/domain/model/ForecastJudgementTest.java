package com.airlinemanager.banking.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Brief M-a: each band at its edges, met and shortfall, negative actuals and the 10,000 floor of {@code base}. */
class ForecastJudgementTest {

    @ParameterizedTest(name = "forecast {0}, actual {1} -> {2}")
    @CsvSource({
            // met, base = max(|a|, 10,000)
            "100000, 100000, 4",      // exact
            "90000, 100000, 4",       // gap 10,000 = 10 % of 100,000: edge, +4
            "89999, 100000, 2",       // gap 10,001: past 10 %
            "75000, 100000, 2",       // gap 25,000 = 25 %: edge, +2
            "74999, 100000, 0",       // gap 25,001: far too low, not rewarded
            "-1000000, 100000, 0",
            // met with the 10,000 floor: a = 2,000, base 10,000
            "1000, 2000, 4",          // gap 1,000 <= 1,000
            "999, 2000, 2",           // gap 1,001
            "-500, 2000, 2",          // gap 2,500 <= 2,500
            "-501, 2000, 0",          // gap 2,501
            // met with a negative actual: a = -50,000, base 50,000
            "-55000, -50000, 4",      // gap 5,000 <= 5,000
            "-55001, -50000, 2",
            "-62500, -50000, 2",      // gap 12,500 <= 12,500
            "-62501, -50000, 0",
            // shortfall, base = max(|f|, 10,000)
            "100000, 95000, -2",      // gap 5,000 = 5 %: edge
            "100000, 94999, -5",
            "100000, 80000, -5",      // gap 20,000 = 20 %: edge
            "100000, 79999, -10",
            "100000, -100000, -10",
            // shortfall with the 10,000 floor: f = 1,000, base 10,000
            "1000, 500, -2",          // gap 500 <= 500
            "1000, 499, -5",          // gap 501
            "1000, -1000, -5",        // gap 2,000 <= 2,000
            "1000, -1001, -10",
            // shortfall with a negative forecast: f = -20,000, base 20,000
            "-20000, -21000, -2",     // gap 1,000 <= 1,000
            "-20000, -21001, -5",
            "-20000, -24000, -5",     // gap 4,000 <= 4,000
            "-20000, -24001, -10",
            // zero on both sides
            "0, 0, 4",
            "0, -500, -2",
            "0, -501, -5"
    })
    void bands(long forecast, long actual, int change) {
        assertThat(ForecastJudgement.scoreChange(forecast, actual)).isEqualTo(change);
    }

    @Test
    void aDayWithoutAResultIsTheWorstShortfall() {
        assertThat(ForecastJudgement.scoreChange(100_000, (Long) null)).isEqualTo(-10);
        assertThat(ForecastJudgement.scoreChange(100_000, Long.valueOf(100_000))).isEqualTo(4);
    }

    @Test
    void extremeValuesStayInsideALong() {
        long max = MarketRules.MAX_FORECAST_ABS;
        assertThat(ForecastJudgement.scoreChange(max, -max)).isEqualTo(-10);
        assertThat(ForecastJudgement.scoreChange(-max, max)).isZero();
        assertThat(ForecastJudgement.scoreChange(0, Long.MAX_VALUE)).isZero(); // actual clamped
        assertThatThrownBy(() -> ForecastJudgement.scoreChange(max + 1, 0))
                .isInstanceOf(InvariantViolationException.class);
    }
}
