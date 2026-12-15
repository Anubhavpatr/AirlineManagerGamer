package com.airlinemanager.cargo.domain;

import com.airlinemanager.cargo.domain.event.CargoLossRequested;
import com.airlinemanager.cargo.domain.event.CargoRevenueRequested;
import com.airlinemanager.cargo.domain.model.AircraftId;
import com.airlinemanager.cargo.domain.model.CargoCursor;
import com.airlinemanager.cargo.domain.model.CargoDay;
import com.airlinemanager.cargo.domain.model.CargoDayStatus;
import com.airlinemanager.cargo.domain.model.CargoMarket;
import com.airlinemanager.cargo.domain.model.CargoRequestIds;
import com.airlinemanager.cargo.domain.model.CargoRouteLine;
import com.airlinemanager.cargo.domain.model.CargoServiceId;
import com.airlinemanager.cargo.domain.model.CargoSettings;
import com.airlinemanager.cargo.domain.model.CargoTerms;
import com.airlinemanager.cargo.domain.model.FreighterSegment;
import com.airlinemanager.cargo.domain.model.Iata;
import com.airlinemanager.cargo.domain.model.MarketSize;
import com.airlinemanager.cargo.domain.model.MarketStatus;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RatePeriod;
import com.airlinemanager.cargo.domain.model.RouteId;
import com.airlinemanager.cargo.domain.model.WalletAnswer;
import com.airlinemanager.cargo.domain.model.WeeklyDepartures;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Round 13 brief C-b and C-d: a route's day, the day's sum and its wallet request. */
class CargoRouteLineAndDayTest {

    static final PlayerId PLAYER = PlayerId.of("11111111-2222-3333-4444-555555555555");
    static final RouteId ROUTE = RouteId.of("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    static final LocalDate MONDAY = LocalDate.parse("2026-12-14");
    static final Instant MONDAY_START = Instant.parse("2026-12-14T00:00:00Z");
    static final Instant NOW = Instant.parse("2026-12-15T00:00:10Z");

    static CargoMarket market(long rate) {
        return CargoMarket.restore(ROUTE, PLAYER, new Iata("DXB"), new Iata("LHR"),
                new CargoTerms(5_500, new MarketSize(10), new MarketSize(10)), null, MarketStatus.OPEN,
                List.of(new RatePeriod(MONDAY, rate)));
    }

    static FreighterSegment freighter(int tonnes, Instant from, Instant to, Integer... minutes) {
        return new FreighterSegment(UUID.randomUUID(), new AircraftId(UUID.randomUUID()), ROUTE, PLAYER, tonnes,
                WeeklyDepartures.of(List.of(minutes)), null, from, to);
    }

    static CargoSettings settings(CargoServiceId id, int setting) {
        return new CargoSettings(Map.of(id, setting));
    }

    @Test
    void capacityLimitsTheTonnesOfBothLegs() {
        CargoRouteLine line = CargoRouteLine.of(market(610), MONDAY,
                List.of(freighter(60, MONDAY_START, null, 480)), CargoSettings.NEUTRAL);
        assertThat(line).isEqualTo(new CargoRouteLine(120, 73_200, 16_800, 0));
    }

    @Test
    void demandLimitsTheTonnesButEveryFlightIsPaid() {
        CargoRouteLine line = CargoRouteLine.of(market(610), MONDAY,
                List.of(freighter(60, MONDAY_START, null, 0, 480, 1_439)), CargoSettings.NEUTRAL);
        assertThat(line).isEqualTo(new CargoRouteLine(280, 170_800, 50_400, 0));
    }

    @Test
    void onlyThatWeekdaysDeparturesWhileTheSegmentWasInForceCount() {
        Instant noon = MONDAY_START.plus(Duration.ofHours(12));
        FreighterSegment closedAtNoon = freighter(20, MONDAY_START.minusSeconds(1), noon, 480, 720, 1_440);
        FreighterSegment fromNoon = freighter(20, noon, null, 480, 720, 900);
        assertThat(closedAtNoon.departuresOn(MONDAY)).isEqualTo(1);
        assertThat(fromNoon.departuresOn(MONDAY)).isEqualTo(2);
        assertThat(fromNoon.weekdayCapacity(MONDAY)).isEqualTo(60);
        assertThat(CargoRouteLine.of(market(610), MONDAY, List.of(closedAtNoon, fromNoon), CargoSettings.NEUTRAL)
                .tonnes()).isEqualTo(120);
    }

    @Test
    void servicesCostPerTonneAndNeverLessThanNothing() {
        List<FreighterSegment> one = List.of(freighter(60, MONDAY_START, null, 480));
        assertThat(CargoRouteLine.of(market(610), MONDAY, one, settings(CargoServiceId.COLD_CHAIN, 2)).serviceCost())
                .isEqualTo(240);
        assertThat(CargoRouteLine.of(market(610), MONDAY, one, settings(CargoServiceId.COLD_CHAIN, -2)).serviceCost())
                .isZero();
        // PRIORITY_RAMP +2: TRANSIT 560, revenue +1.2 %
        assertThat(CargoRouteLine.of(market(610), MONDAY, one, settings(CargoServiceId.PRIORITY_RAMP, 2)).revenue())
                .isEqualTo(74_078);
    }

    @Test
    void aProfitIsCreditedOnceUnderADeterministicRequestId() {
        CargoDay day = CargoDay.settle(PLAYER, MONDAY, List.of(new CargoRouteLine(120, 73_200, 16_800, 240),
                new CargoRouteLine(10, 1_000, 300, 0)), NOW);
        assertThat(day.net()).isEqualTo(56_860);
        assertThat(day.status()).isEqualTo(CargoDayStatus.PENDING);
        assertThat(day.requestId()).isEqualTo(CargoRequestIds.day(PLAYER, MONDAY));
        assertThat(day.requestId().version()).isEqualTo(5);
        assertThat(day.requestId().variant()).isEqualTo(2);
        assertThat(CargoRequestIds.day(PLAYER, MONDAY.plusDays(1))).isNotEqualTo(day.requestId());
        assertThat(day.pullDomainEvents()).singleElement().isInstanceOfSatisfying(CargoRevenueRequested.class, e -> {
            assertThat(e.amount()).isEqualTo(56_860);
            assertThat(e.requestId()).isEqualTo(day.requestId());
        });
        assertThat(day.applyAnswer(WalletAnswer.DEBITED)).isFalse(); // not what was asked
        assertThat(day.applyAnswer(WalletAnswer.CREDITED)).isTrue();
        assertThat(day.applyAnswer(WalletAnswer.CREDITED)).isFalse();
        assertThat(day.status()).isEqualTo(CargoDayStatus.SETTLED);
    }

    @Test
    void aLossIsDebitedAndStaysUnpaidWhenRefused() {
        CargoDay day = CargoDay.settle(PLAYER, MONDAY, List.of(new CargoRouteLine(0, 0, 16_800, 0)), NOW);
        assertThat(day.pullDomainEvents()).singleElement().isInstanceOfSatisfying(CargoLossRequested.class,
                e -> assertThat(e.amount()).isEqualTo(16_800));
        assertThat(day.applyAnswer(WalletAnswer.CREDITED)).isFalse();
        assertThat(day.applyAnswer(WalletAnswer.DEBIT_REJECTED)).isTrue();
        assertThat(day.status()).isEqualTo(CargoDayStatus.UNPAID);
        assertThat(day.applyAnswer(WalletAnswer.DEBITED)).isFalse();
        assertThat(day.pullDomainEvents()).isEmpty();
    }

    @Test
    void aDayOfZeroIsSettledWithoutTheWallet() {
        CargoDay day = CargoDay.settle(PLAYER, MONDAY, List.of(), NOW);
        assertThat(day.status()).isEqualTo(CargoDayStatus.SETTLED);
        assertThat(day.pullDomainEvents()).isEmpty();
    }

    @Test
    void theCursorSettlesOnlyTheLastCompleteDay() {
        CargoCursor cursor = new CargoCursor(PLAYER, MONDAY);
        assertThat(cursor.dueDay(MONDAY.minusDays(1))).isEmpty();
        assertThat(cursor.dueDay(MONDAY)).contains(MONDAY);
        assertThat(cursor.dueDay(MONDAY.plusDays(3))).contains(MONDAY.plusDays(3));
        assertThat(cursor.skippedBefore(MONDAY.plusDays(3))).isEqualTo(3);
        assertThat(cursor.settled(MONDAY.plusDays(3)).nextGameDay()).isEqualTo(MONDAY.plusDays(4));
    }
}
