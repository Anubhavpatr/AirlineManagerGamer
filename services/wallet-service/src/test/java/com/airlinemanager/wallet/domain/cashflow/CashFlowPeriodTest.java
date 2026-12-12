package com.airlinemanager.wallet.domain.cashflow;

import com.airlinemanager.domaincore.InvariantViolationException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CashFlowPeriodTest {

    static final Instant NOW = Instant.parse("2026-12-13T12:00:00Z");

    @Test
    void defaultsToTheLastSevenDaysEndingNow() {
        assertThat(CashFlowPeriod.resolve(null, null, NOW))
                .isEqualTo(new CashFlowPeriod(NOW.minus(Duration.ofDays(7)), NOW));
    }

    @Test
    void aMissingFromIsSevenDaysBeforeTo() {
        Instant to = Instant.parse("2026-12-01T00:00:00Z");
        assertThat(CashFlowPeriod.resolve(null, to, NOW).from()).isEqualTo(Instant.parse("2026-11-24T00:00:00Z"));
    }

    @Test
    void aMissingToIsNow() {
        Instant from = Instant.parse("2026-12-10T00:00:00Z");
        assertThat(CashFlowPeriod.resolve(from, null, NOW)).isEqualTo(new CashFlowPeriod(from, NOW));
    }

    @Test
    void thirtyOneDaysIsAllowedOneNanosecondMoreIsTooLarge() {
        Instant from = Instant.parse("2026-11-01T00:00:00Z");
        assertThat(new CashFlowPeriod(from, from.plus(Duration.ofDays(31))).to()).isEqualTo("2026-12-02T00:00:00Z");
        assertCode(() -> new CashFlowPeriod(from, from.plus(Duration.ofDays(31)).plusNanos(1)), "wallet.range_too_large");
    }

    @Test
    void fromMustBeBeforeTo() {
        assertCode(() -> new CashFlowPeriod(NOW, NOW), "wallet.invalid_range");
        assertCode(() -> new CashFlowPeriod(NOW, NOW.minusSeconds(1)), "wallet.invalid_range");
        assertCode(() -> CashFlowPeriod.resolve(NOW.plusSeconds(1), null, NOW), "wallet.invalid_range");
    }

    @Test
    void theRangeIsHalfOpen() {
        CashFlowPeriod period = new CashFlowPeriod(NOW.minusSeconds(60), NOW);
        assertThat(period.contains(NOW.minusSeconds(60))).isTrue();
        assertThat(period.contains(NOW.minusNanos(1))).isTrue();
        assertThat(period.contains(NOW)).isFalse();
    }

    private static void assertCode(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOf(InvariantViolationException.class)
                .extracting(e -> ((InvariantViolationException) e).code()).isEqualTo(code);
    }
}
