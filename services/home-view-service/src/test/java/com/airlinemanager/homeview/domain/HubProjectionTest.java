package com.airlinemanager.homeview.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.homeview.domain.model.Coordinates;
import com.airlinemanager.homeview.domain.model.HomeHub;
import com.airlinemanager.homeview.domain.model.HubId;
import com.airlinemanager.homeview.domain.model.HubProjection;
import com.airlinemanager.homeview.domain.model.Iata;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HubProjectionTest {

    static final Instant T0 = Instant.parse("2026-12-12T04:14:51Z");
    final HubId id = new HubId(UUID.randomUUID());
    final PlayerId player = new PlayerId(UUID.randomUUID());
    final HomeHub dxb = new HomeHub(id, player, new Iata("DXB"), new Coordinates(25.2528, 55.3644));
    final HubProjection hub = HubProjection.unknown(id);

    @Test
    void anUnknownHubShowsNothing() {
        assertThat(hub.hubId()).isEqualTo(id);
        assertThat(hub.hub()).isEmpty();
        assertThat(hub.eventAt()).isEmpty();
    }

    @Test
    void openingAnUnknownHubShowsIt() {
        assertThat(hub.hubOpened(dxb, T0)).isTrue();

        assertThat(hub.hub()).contains(dxb);
        assertThat(hub.eventAt()).contains(T0);
    }

    @Test
    void aLaterOrSimultaneousOpenReplacesTheHub() {
        HomeHub moved = new HomeHub(id, player, new Iata("DXB"), new Coordinates(25.25, 55.36));
        hub.hubOpened(dxb, T0);

        assertThat(hub.hubOpened(moved, T0)).isTrue();
        assertThat(hub.hub()).contains(moved);
        assertThat(hub.hubOpened(dxb, T0.plusSeconds(1))).isTrue();
        assertThat(hub.hub()).contains(dxb);
        assertThat(hub.eventAt()).contains(T0.plusSeconds(1));
    }

    @Test
    void anOlderOpenIsStale() {
        HubProjection restored = HubProjection.restore(dxb, T0);
        HomeHub older = new HomeHub(id, player, new Iata("DXB"), new Coordinates(0, 0));

        assertThat(restored.hubOpened(older, T0.minusMillis(1))).isFalse();
        assertThat(restored.hub()).contains(dxb);
        assertThat(restored.eventAt()).contains(T0);
    }

    @Test
    void invariants() {
        HomeHub other = new HomeHub(new HubId(UUID.randomUUID()), player, new Iata("LHR"), new Coordinates(51.47, -0.45));
        assertThatThrownBy(() -> hub.hubOpened(other, T0)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> hub.hubOpened(null, T0)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> hub.hubOpened(dxb, null)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> HubProjection.restore(dxb, null)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> HubProjection.unknown(null)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new HomeHub(id, player, null, new Coordinates(0, 0)))
                .isInstanceOf(InvariantViolationException.class).hasFieldOrPropertyWithValue("code", "home.invalid_hub");
        assertThatThrownBy(() -> new HomeHub(id, null, new Iata("DXB"), new Coordinates(0, 0)))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new HomeHub(id, player, new Iata("DXB"), null))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new HomeHub(null, player, new Iata("DXB"), new Coordinates(0, 0)))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void hubIdIsAUuid() {
        UUID uuid = UUID.randomUUID();
        assertThat(HubId.of(uuid.toString())).isEqualTo(new HubId(uuid));
        assertThat(HubId.of(uuid.toString()).toString()).isEqualTo(uuid.toString());
        assertThatThrownBy(() -> HubId.of("hub-1")).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "home.invalid_hub_id");
        assertThatThrownBy(() -> HubId.of(null)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new HubId(null)).isInstanceOf(InvariantViolationException.class);
    }
}
