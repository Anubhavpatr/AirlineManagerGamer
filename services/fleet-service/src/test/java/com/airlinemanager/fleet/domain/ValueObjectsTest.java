package com.airlinemanager.fleet.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.fleet.domain.exception.InvalidCabinException;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.FitRule;
import com.airlinemanager.fleet.domain.model.GameClock;
import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.OwnedRoute;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.Registration;
import com.airlinemanager.fleet.domain.model.RoundTrip;
import com.airlinemanager.fleet.domain.model.RouteId;
import com.airlinemanager.fleet.domain.model.RouteStatus;
import com.airlinemanager.fleet.domain.model.RunwayCategory;
import com.airlinemanager.fleet.domain.model.WearRules;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Random;
import java.util.UUID;

import static com.airlinemanager.fleet.domain.Fixtures.LONG;
import static com.airlinemanager.fleet.domain.Fixtures.PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.SMALL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ValueObjectsTest {

    @Test
    void cabinLayoutCountsUnitsAndRejectsNegative() {
        assertThat(new CabinLayout(10, 5, 2).units()).isEqualTo(10 + 10 + 6);
        assertThat(new CabinLayout(10, 5, 2).seats()).isEqualTo(17);
        assertThatThrownBy(() -> new CabinLayout(-1, 5, 0)).isInstanceOf(InvalidCabinException.class);
        assertThatThrownBy(() -> new CabinLayout(1, -1, 0)).isInstanceOf(InvalidCabinException.class);
        assertThatThrownBy(() -> new CabinLayout(1, 0, -1)).isInstanceOf(InvalidCabinException.class);
        assertThatThrownBy(() -> new CabinLayout(0, 0, 0).requireFits(SMALL.snapshot()))
                .as("a passenger aircraft needs a seat").isInstanceOf(InvalidCabinException.class)
                .hasFieldOrPropertyWithValue("code", "fleet.invalid_cabin");
    }

    @Test
    void roundTripIsTwoFlightsPlusAnHourOnTheGroundEach() {
        // 860 km at 860 km/h: exactly 60 min a leg → 2 × (60 + 60)
        assertThat(RoundTrip.of(860, 860).minutes()).isEqualTo(240);
        // A leg of 60.07 min rounds up to 61.
        assertThat(RoundTrip.of(861, 860).minutes()).isEqualTo(242);
        assertThat(RoundTrip.of(0, 860).minutes()).isEqualTo(120);
        assertThat(RoundTrip.of(860, 860).maxWeeklyRotations()).isEqualTo(42); // 10,080 / 240
        assertThat(RoundTrip.WEEK_MINUTES).isEqualTo(168 * 60);
        // 15,000 km at 520 km/h: 1,731 min a leg, 3,582 a trip: 2 a week
        assertThat(RoundTrip.of(15_000, 520).maxWeeklyRotations()).isEqualTo(2);
    }

    @Test
    void fitRuleNeedsRangeAndTheShorterRunway() {
        OwnedRoute ok = Fixtures.route(9800, 8, 9);
        assertThat(FitRule.fits(LONG.snapshot(), ok)).isTrue();
        assertThat(FitRule.fits(LONG.snapshot(), Fixtures.route(9801, 8, 9))).isFalse();
        assertThat(FitRule.fits(LONG.snapshot(), Fixtures.route(100, 9, 7))).isFalse();
        assertThat(FitRule.fits(SMALL.snapshot(), Fixtures.route(100, 3, 3))).isTrue();
        assertThat(FitRule.fits(SMALL.snapshot(), Fixtures.route(100, 2, 10))).isFalse();
    }

    @Test
    void fitRuleNeedsKnownCategories() {
        OwnedRoute unknown = OwnedRoute.opened(RouteId.of(UUID.randomUUID().toString()), PLAYER, new Iata("LHR"),
                new Iata("CDG"), 350);
        assertThatThrownBy(() -> FitRule.fits(SMALL.snapshot(), unknown)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void ownedRouteRules() {
        RouteId id = new RouteId(UUID.randomUUID());
        OwnedRoute tombstone = OwnedRoute.tombstone(id, PLAYER);
        assertThat(tombstone.status()).isEqualTo(RouteStatus.CLOSED);
        assertThat(tombstone.isActiveFor(PLAYER)).isFalse();
        OwnedRoute open = OwnedRoute.opened(id, PLAYER, new Iata("LHR"), new Iata("CDG"), 350);
        assertThat(open.isActiveFor(PLAYER)).isTrue();
        assertThat(open.isActiveFor(new PlayerId(UUID.randomUUID()))).isFalse();
        assertThat(open.runwayCategory()).isEmpty();
        assertThat(open.withCategories(new RunwayCategory(9), new RunwayCategory(8)).runwayCategory())
                .contains(new RunwayCategory(8));
        assertThatThrownBy(() -> new OwnedRoute(id, PLAYER, null, null, 0, RouteStatus.ACTIVE, null, null))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void runwayCategoryIsOneToTen() {
        new RunwayCategory(1);
        new RunwayCategory(10);
        assertThatThrownBy(() -> new RunwayCategory(0)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new RunwayCategory(11)).isInstanceOf(InvariantViolationException.class);
        assertThat(new RunwayCategory(5).accepts(new RunwayCategory(5))).isTrue();
        assertThat(new RunwayCategory(5).accepts(new RunwayCategory(6))).isFalse();
    }

    @Test
    void gameClockConvertsRealDurations() {
        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        GameClock clock = new GameClock(Instant.parse("2066-01-01T00:00:00Z"), start, 60, start);
        assertThat(clock.gameDurationBetween(start, start.plusSeconds(10))).isEqualTo(Duration.ofMinutes(10));
        // Before the start the clock stands still.
        assertThat(clock.gameDurationBetween(start.minusSeconds(100), start.plusSeconds(1)))
                .isEqualTo(Duration.ofMinutes(1));
        assertThat(clock.gameDurationBetween(start.minusSeconds(100), start.minusSeconds(1))).isZero();
        assertThat(clock.gameDurationBetween(start.plusSeconds(5), start)).isZero();
        assertThat(GameClock.notStarted().gameDurationBetween(start, start.plus(Duration.ofDays(999)))).isZero();
        assertThat(clock.isNewerThan(start.minusSeconds(1))).isTrue();
        assertThat(clock.isNewerThan(start)).isFalse();
    }

    @Test
    void wearRules() {
        assertThat(WearRules.ageBand(0)).isEqualTo(1);
        assertThat(WearRules.ageBand(29)).isEqualTo(1);
        assertThat(WearRules.ageBand(30)).isEqualTo(2);
        assertThat(WearRules.ageBand(119)).isEqualTo(4);
        assertThat(WearRules.ageBand(120)).isEqualTo(5);
        assertThat(WearRules.ageBand(10_000)).isEqualTo(5);
        assertThat(WearRules.rateBasisPointsPerHour(1)).isEqualTo(10);
        assertThat(WearRules.rateBasisPointsPerHour(5)).isEqualTo(25);
        // 100 flown hours: 10 % in band 1, 25 % in band 5
        assertThat(WearRules.wearBasisPoints(6000, 1)).isEqualTo(1000);
        assertThat(WearRules.wearBasisPoints(6000, 2)).isEqualTo(1200);
        assertThat(WearRules.wearBasisPoints(6000, 3)).isEqualTo(1500);
        assertThat(WearRules.wearBasisPoints(6000, 4)).isEqualTo(2000);
        assertThat(WearRules.wearBasisPoints(6000, 5)).isEqualTo(2500);
        assertThat(WearRules.wearBasisPoints(1_000_000, 5)).isEqualTo(10_000);
    }

    @Test
    void registrationsAndModelIds() {
        Registration random = Registration.random(new Random(7));
        assertThat(random.value()).matches("AM-[A-Z0-9]{4}");
        assertThatThrownBy(() -> new Registration("AM-7q3k")).isInstanceOf(InvariantViolationException.class);
        new AircraftModelId("KS-40");
        new AircraftModelId("MR-500");
        assertThatThrownBy(() -> new AircraftModelId("ks-40")).isInstanceOf(InvariantViolationException.class);
        assertThat(Iata.parse(" lhr ")).isEqualTo(new Iata("LHR"));
    }
}
