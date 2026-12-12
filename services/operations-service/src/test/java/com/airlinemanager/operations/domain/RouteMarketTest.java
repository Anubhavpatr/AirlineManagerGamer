package com.airlinemanager.operations.domain;

import com.airlinemanager.operations.domain.event.FaresChanged;
import com.airlinemanager.operations.domain.exception.FareChangeCooldownException;
import com.airlinemanager.operations.domain.exception.FareOutOfRangeException;
import com.airlinemanager.operations.domain.exception.RouteClosedException;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.MarketStatus;
import com.airlinemanager.operations.domain.model.RouteMarket;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static com.airlinemanager.operations.domain.Fixtures.DEMAND;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY_10;
import static com.airlinemanager.operations.domain.Fixtures.NOW;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.openMarket;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RouteMarketTest {

    private static final Fares REFERENCE = new Fares(130, 338, 585);
    private static final Fares CHEAPER = new Fares(100, 300, 500);
    private static final Duration DAY = Duration.ofDays(1);

    @Test
    void opensAtTheReferenceFaresFromItsOpeningDay() {
        RouteMarket market = openMarket(MONDAY_10);
        assertThat(market.fares()).isEqualTo(REFERENCE);
        assertThat(market.faresOn(MONDAY)).contains(REFERENCE);
        assertThat(market.faresOn(MONDAY.minusDays(3))).as("before opening: the first fares").contains(REFERENCE);
        assertThat(market.faresChangeableAt(DAY)).isEqualTo(MONDAY_10);
        assertThat(market.pullDomainEvents()).isEmpty();
    }

    @Test
    void newFaresApplyFromTheNextGameDayAndAreAnnounced() {
        RouteMarket market = openMarket(MONDAY_10);
        Instant at = MONDAY_10.plusSeconds(3600);

        assertThat(market.changeFares(CHEAPER, DEMAND, DAY, at, NOW)).isTrue();

        assertThat(market.fares()).isEqualTo(CHEAPER);
        assertThat(market.faresOn(MONDAY)).contains(REFERENCE);
        assertThat(market.faresOn(MONDAY.plusDays(1))).contains(CHEAPER);
        assertThat(market.faresChangeableAt(DAY)).isEqualTo(at.plus(DAY));
        assertThat(market.pullDomainEvents()).singleElement().isInstanceOfSatisfying(FaresChanged.class, e -> {
            assertThat(e.routeId()).isEqualTo(ROUTE);
            assertThat(e.playerId()).isEqualTo(PLAYER);
            assertThat(e.fares()).isEqualTo(CHEAPER);
            assertThat(e.effectiveFromGameDay()).isEqualTo(MONDAY.plusDays(1));
            assertThat(e.occurredAt()).isEqualTo(NOW);
        });
    }

    @Test
    void theCooldownIsGameTime() {
        RouteMarket market = openMarket(MONDAY_10);
        Instant first = MONDAY_10.plusSeconds(60);
        market.changeFares(CHEAPER, DEMAND, DAY, first, NOW);

        assertThatThrownBy(() -> market.changeFares(REFERENCE, DEMAND, DAY, first.plus(DAY).minusSeconds(1), NOW))
                .isInstanceOfSatisfying(FareChangeCooldownException.class,
                        e -> assertThat(e.changeableAt()).isEqualTo(first.plus(DAY)));
        assertThat(market.changeFares(REFERENCE, DEMAND, DAY, first.plus(DAY), NOW)).isTrue();
        assertThat(market.faresOn(MONDAY.plusDays(2))).contains(REFERENCE);
    }

    @Test
    void theSameFaresAgainChangeNothingEvenInTheCooldown() {
        RouteMarket market = openMarket(MONDAY_10);
        market.changeFares(CHEAPER, DEMAND, DAY, MONDAY_10, NOW);
        market.pullDomainEvents();

        assertThat(market.changeFares(CHEAPER, DEMAND, DAY, MONDAY_10.plusSeconds(5), NOW)).isFalse();
        assertThat(market.pullDomainEvents()).isEmpty();
    }

    @Test
    void twoChangesOnOneGameDayLeaveOnePeriodForTheNextDay() {
        RouteMarket market = openMarket(MONDAY_10);
        Duration hour = Duration.ofHours(1);
        market.changeFares(CHEAPER, DEMAND, hour, MONDAY_10, NOW);
        Fares dearer = new Fares(200, 400, 700);
        market.changeFares(dearer, DEMAND, hour, MONDAY_10.plus(hour), NOW);

        assertThat(market.history()).hasSize(2);
        assertThat(market.faresOn(MONDAY.plusDays(1))).contains(dearer);
    }

    @Test
    void faresOutsideTheirBoundsAreRefused() {
        RouteMarket market = openMarket(MONDAY_10);
        assertThatThrownBy(() -> market.changeFares(new Fares(64, 338, 585), DEMAND, DAY, MONDAY_10, NOW))
                .isInstanceOf(FareOutOfRangeException.class);
        assertThatThrownBy(() -> market.changeFares(new Fares(130, 338, 1171), DEMAND, DAY, MONDAY_10, NOW))
                .isInstanceOf(FareOutOfRangeException.class);
        assertThat(market.fares()).isEqualTo(REFERENCE);
    }

    @Test
    void aClosedRouteKeepsItsFaresAndRefusesChanges() {
        RouteMarket market = openMarket(MONDAY_10);
        assertThat(market.close(MONDAY_10.plusSeconds(10))).isTrue();
        assertThat(market.close(MONDAY_10.plusSeconds(20))).isFalse();
        assertThat(market.status()).isEqualTo(MarketStatus.CLOSED);
        assertThat(market.closedAtGame()).contains(MONDAY_10.plusSeconds(10));
        assertThat(market.faresOn(MONDAY)).contains(REFERENCE);
        assertThatThrownBy(() -> market.changeFares(CHEAPER, DEMAND, DAY, MONDAY_10, NOW))
                .isInstanceOf(RouteClosedException.class);
    }

    @Test
    void aTombstoneHasNoFares() {
        RouteMarket tombstone = RouteMarket.tombstone(ROUTE, PLAYER, MONDAY_10);
        assertThat(tombstone.isTombstone()).isTrue();
        assertThat(tombstone.status()).isEqualTo(MarketStatus.CLOSED);
        assertThat(tombstone.faresOn(MONDAY)).isEmpty();
    }
}
