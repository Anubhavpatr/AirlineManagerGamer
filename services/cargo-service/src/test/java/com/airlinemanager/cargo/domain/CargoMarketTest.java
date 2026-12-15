package com.airlinemanager.cargo.domain;

import com.airlinemanager.cargo.domain.exception.RateChangeCooldownException;
import com.airlinemanager.cargo.domain.exception.RateOutOfRangeException;
import com.airlinemanager.cargo.domain.model.CargoMarket;
import com.airlinemanager.cargo.domain.model.CargoTerms;
import com.airlinemanager.cargo.domain.model.Iata;
import com.airlinemanager.cargo.domain.model.MarketSize;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 13 brief C-b: a market's rate history, range and cooldown. */
class CargoMarketTest {

    static final PlayerId PLAYER = PlayerId.of("11111111-2222-3333-4444-555555555555");
    static final RouteId ROUTE = RouteId.of("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    static final Instant OPENED = Instant.parse("2026-12-14T09:00:00Z");
    static final LocalDate MONDAY = LocalDate.parse("2026-12-14");

    final CargoMarket market = CargoMarket.open(ROUTE, PLAYER, new Iata("DXB"), new Iata("LHR"),
            new CargoTerms(5_500, new MarketSize(10), new MarketSize(10)), OPENED);

    @Test
    void theRateStartsAtTheReferenceAndChangesFromTheNextDay() {
        assertThat(market.rateOn(MONDAY)).contains(610L);
        assertThat(market.changeRate(700L, CargoMarket.RATE_COOLDOWN, OPENED)).isTrue();
        assertThat(market.rateOn(MONDAY)).contains(610L);
        assertThat(market.nextRateAfter(MONDAY)).contains(700L);
        assertThat(market.rateOn(MONDAY.plusDays(1))).contains(700L);
        assertThat(market.nextRateAfter(MONDAY.plusDays(1))).isEmpty();
        assertThat(market.rateChangeableAt(CargoMarket.RATE_COOLDOWN, OPENED))
                .contains(OPENED.plus(CargoMarket.RATE_COOLDOWN));
    }

    @Test
    void oneChangePerGameDay() {
        market.changeRate(700L, CargoMarket.RATE_COOLDOWN, OPENED);
        assertThat(market.changeRate(700L, CargoMarket.RATE_COOLDOWN, OPENED)).isFalse();
        assertThatThrownBy(() -> market.changeRate(650L, CargoMarket.RATE_COOLDOWN, OPENED.plusSeconds(86_399)))
                .isInstanceOfSatisfying(RateChangeCooldownException.class,
                        e -> assertThat(e.changeableAt()).isEqualTo(OPENED.plusSeconds(86_400)));
        assertThat(market.changeRate(650L, CargoMarket.RATE_COOLDOWN, OPENED.plusSeconds(86_400))).isTrue();
    }

    @Test
    void theRangeIsCheckedBeforeTheCooldown() {
        market.changeRate(700L, CargoMarket.RATE_COOLDOWN, OPENED);
        for (Long bad : Arrays.asList(null, 304L, 1_221L, 0L, -5L)) {
            assertThatThrownBy(() -> market.changeRate(bad, CargoMarket.RATE_COOLDOWN, OPENED))
                    .isInstanceOf(RateOutOfRangeException.class);
        }
    }

    @Test
    void aTombstoneIsClosedWithoutARate() {
        CargoMarket tombstone = CargoMarket.tombstone(ROUTE, PLAYER);
        assertThat(tombstone.isTombstone()).isTrue();
        assertThat(tombstone.close()).isFalse();
        assertThat(tombstone.rateOn(MONDAY)).isEmpty();
        assertThat(market.close()).isTrue();
        assertThat(market.rateOn(MONDAY)).contains(610L);
    }
}
