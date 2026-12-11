package com.airlinemanager.homeview.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.homeview.domain.model.Coordinates;
import com.airlinemanager.homeview.domain.model.HomeRoute;
import com.airlinemanager.homeview.domain.model.Iata;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.RouteId;
import com.airlinemanager.homeview.domain.model.RouteProjection;
import com.airlinemanager.homeview.domain.model.RouteProjection.State;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RouteProjectionTest {

    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");
    final RouteId id = new RouteId(UUID.randomUUID());
    final PlayerId player = new PlayerId(UUID.randomUUID());
    final HomeRoute dxbLhr = new HomeRoute(id, player, new Iata("DXB"), new Iata("LHR"),
            new Coordinates(25.2532, 55.3657), new Coordinates(51.47, -0.4543));
    final RouteProjection route = RouteProjection.unknown(id);

    @Test
    void openingAnUnknownRouteShowsIt() {
        assertThat(route.routeOpened(dxbLhr, T0)).isTrue();

        assertThat(route.state()).isEqualTo(State.OPEN);
        assertThat(route.route()).contains(dxbLhr);
        assertThat(route.eventAt()).contains(T0);
    }

    @Test
    void closingAnOpenRouteRemovesItAndKeepsTheTombstone() {
        route.routeOpened(dxbLhr, T0);

        assertThat(route.routeClosed(player, T0.plusSeconds(60))).isTrue();

        assertThat(route.state()).isEqualTo(State.CLOSED);
        assertThat(route.route()).isEmpty();
        assertThat(route.playerId()).contains(player);
        assertThat(route.eventAt()).contains(T0.plusSeconds(60));
    }

    @Test
    void aCloseThatOvertookTheOpenIsKeptAndTheLateOpenIsIgnored() {
        assertThat(route.routeClosed(player, T0.plusSeconds(60))).isTrue();
        assertThat(route.state()).isEqualTo(State.CLOSED);

        assertThat(route.routeOpened(dxbLhr, T0)).isFalse();
        assertThat(route.state()).isEqualTo(State.CLOSED);
        assertThat(route.route()).isEmpty();
    }

    @Test
    void aClosedRouteNeverOpensAgainEvenWithALaterEventTime() {
        route.routeOpened(dxbLhr, T0);
        route.routeClosed(player, T0.plusSeconds(60));

        assertThat(route.routeOpened(dxbLhr, T0.plusSeconds(120))).isFalse();
        assertThat(route.state()).isEqualTo(State.CLOSED);
    }

    @Test
    void aSecondCloseChangesNothing() {
        route.routeClosed(player, T0);

        assertThat(route.routeClosed(player, T0.plusSeconds(10))).isFalse();
        assertThat(route.eventAt()).contains(T0);
    }

    @Test
    void anOlderEventIsStale() {
        route.routeOpened(dxbLhr, T0.plusSeconds(60));

        assertThat(route.routeOpened(dxbLhr, T0)).isFalse();
        assertThat(route.routeClosed(player, T0)).isFalse();
        assertThat(route.state()).isEqualTo(State.OPEN);
        assertThat(route.eventAt()).contains(T0.plusSeconds(60));
    }

    @Test
    void anEventWithTheSameTimeApplies() {
        route.routeOpened(dxbLhr, T0);

        assertThat(route.routeOpened(dxbLhr, T0)).isTrue();
        assertThat(route.routeClosed(player, T0)).isTrue();
    }

    @Test
    void restoredStatesBehaveLikeLiveOnes() {
        RouteProjection open = RouteProjection.restoreOpen(dxbLhr, T0);
        assertThat(open.state()).isEqualTo(State.OPEN);
        assertThat(open.routeClosed(player, T0.plusSeconds(1))).isTrue();

        RouteProjection closed = RouteProjection.restoreClosed(id, player, T0);
        assertThat(closed.routeOpened(dxbLhr, T0.plusSeconds(1))).isFalse();
    }

    @Test
    void anOpenedRouteMustMatchTheRouteId() {
        RouteProjection other = RouteProjection.unknown(new RouteId(UUID.randomUUID()));

        assertThatThrownBy(() -> other.routeOpened(dxbLhr, T0)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void valueObjectsGuardTheirFormat() {
        assertThatThrownBy(() -> new Iata("dxb")).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new Iata("DX")).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new Iata(null)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new Coordinates(90.1, 0)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new Coordinates(0, -180.5)).isInstanceOf(InvariantViolationException.class);
        assertThat(new Coordinates(-90, 180)).isEqualTo(new Coordinates(-90, 180));
        assertThatThrownBy(() -> RouteId.of("not-a-uuid")).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", RouteId.INVALID);
    }
}
