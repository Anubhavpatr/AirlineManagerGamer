package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.InMemoryFakes.InMemoryHomeDashboardRepository;
import com.airlinemanager.homeview.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.homeview.application.port.in.PlayerCreatedFact;
import com.airlinemanager.homeview.application.port.in.PlayerProfileUpdatedFact;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.WalletOpenedFact;
import com.airlinemanager.homeview.application.service.GetHomeDashboardService;
import com.airlinemanager.homeview.application.service.ProjectPlayerService;
import com.airlinemanager.homeview.application.service.ProjectWalletService;
import com.airlinemanager.homeview.domain.exception.HomeDashboardNotReadyException;
import com.airlinemanager.homeview.domain.model.HomeDashboard;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.WalletSection;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProjectionServicesTest {

    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");
    final Clock clock = Clock.fixed(T0.plusSeconds(60), ZoneOffset.UTC);

    final InMemoryHomeDashboardRepository dashboards = new InMemoryHomeDashboardRepository();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final ProjectPlayerService players = new ProjectPlayerService(dashboards, inbox, clock);
    final ProjectWalletService wallets = new ProjectWalletService(dashboards, inbox, clock);
    final GetHomeDashboardService get = new GetHomeDashboardService(dashboards);
    final PlayerId id = new PlayerId(UUID.randomUUID());

    PlayerCreatedFact created(UUID eventId) {
        return new PlayerCreatedFact(eventId, T0, id, "pilot1", null, 1);
    }

    @Test
    void playerAndWalletEventsBuildOneDashboard() {
        assertThat(players.playerCreated(created(UUID.randomUUID()))).isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(wallets.walletOpened(new WalletOpenedFact(UUID.randomUUID(), T0, id,
                new WalletSection(5_000_000, 100, 0, 0)))).isEqualTo(ProjectionOutcome.APPLIED);

        HomeDashboard dashboard = get.getDashboard(id);
        assertThat(dashboard.player().orElseThrow().displayName()).isEqualTo("pilot1");
        assertThat(dashboard.wallet().orElseThrow().cash()).isEqualTo(5_000_000);
        assertThat(dashboards.locks).containsExactly(id.toString(), id.toString());
    }

    @Test
    void duplicateEventIsDroppedBeforeLocking() {
        UUID eventId = UUID.randomUUID();
        players.playerCreated(created(eventId));

        assertThat(players.playerCreated(created(eventId))).isEqualTo(ProjectionOutcome.DUPLICATE_EVENT);
        assertThat(dashboards.locks).hasSize(1);
        assertThat(dashboards.saves).isEqualTo(1);
    }

    @Test
    void staleEventIsNotSaved() {
        players.playerProfileUpdated(new PlayerProfileUpdatedFact(UUID.randomUUID(), T0.plusSeconds(10), id, "Captain", null));

        assertThat(players.playerCreated(created(UUID.randomUUID()))).isEqualTo(ProjectionOutcome.STALE_EVENT);
        assertThat(dashboards.saves).isEqualTo(1);
        assertThat(get.getDashboard(id).player().orElseThrow().displayName()).isEqualTo("Captain");
    }

    @Test
    void noEventsYetMeansNotReady() {
        assertThatThrownBy(() -> get.getDashboard(id)).isInstanceOf(HomeDashboardNotReadyException.class);
    }
}
