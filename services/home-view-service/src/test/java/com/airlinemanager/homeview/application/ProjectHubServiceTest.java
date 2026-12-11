package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.homeview.application.port.in.HubOpenedFact;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.service.GetHomeHubsService;
import com.airlinemanager.homeview.application.service.ProjectHubService;
import com.airlinemanager.homeview.domain.model.Coordinates;
import com.airlinemanager.homeview.domain.model.HomeHub;
import com.airlinemanager.homeview.domain.model.HubId;
import com.airlinemanager.homeview.domain.model.Iata;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** HubOpened → the player's hubs on Home: opened, duplicate, replay, out of order, per player (ADR 0014). */
class ProjectHubServiceTest {

    static final Instant T0 = Instant.parse("2026-12-12T04:14:51Z");

    final InMemoryHomeHubRepository repository = new InMemoryHomeHubRepository();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final ProjectHubService project = new ProjectHubService(repository, inbox);
    final GetHomeHubsService query = new GetHomeHubsService(repository);
    final PlayerId player = new PlayerId(UUID.randomUUID());

    HomeHub hub(String iata) {
        return new HomeHub(new HubId(UUID.randomUUID()), player, new Iata(iata), new Coordinates(25.2528, 55.3644));
    }

    HubOpenedFact opened(HomeHub hub, Instant at) {
        return new HubOpenedFact(UUID.randomUUID(), at, hub);
    }

    @Test
    void aPlayerWithoutHubsGetsAnEmptyList() {
        assertThat(query.getHubs(player)).isEmpty();
    }

    @Test
    void anOpenedHubIsShownToItsPlayerOnly() {
        HomeHub dxb = hub("DXB");

        assertThat(project.hubOpened(opened(dxb, T0))).isEqualTo(ProjectionOutcome.APPLIED);

        assertThat(query.getHubs(player)).containsExactly(dxb);
        assertThat(query.getHubs(new PlayerId(UUID.randomUUID()))).isEmpty();
        assertThat(repository.locks).containsExactly(dxb.id());
    }

    @Test
    void hubsAreListedInTheOrderTheyWereOpened() {
        HomeHub sin = hub("SIN");
        HomeHub dxb = hub("DXB");
        HomeHub lhr = hub("LHR");
        project.hubOpened(opened(sin, T0));
        project.hubOpened(opened(lhr, T0.plusSeconds(60)));
        project.hubOpened(opened(dxb, T0.plusSeconds(60)));

        assertThat(query.getHubs(player)).containsExactly(sin, dxb, lhr);
    }

    @Test
    void aDuplicateDeliveryIsDroppedBeforeTheLock() {
        HomeHub dxb = hub("DXB");
        HubOpenedFact open = opened(dxb, T0);
        project.hubOpened(open);

        assertThat(project.hubOpened(open)).isEqualTo(ProjectionOutcome.DUPLICATE_EVENT);
        assertThat(repository.locks).hasSize(1);
        assertThat(repository.saves).isEqualTo(1);
        assertThat(query.getHubs(player)).containsExactly(dxb);
    }

    @Test
    void aReplayWithANewEventIdKeepsOneHub() {
        HomeHub dxb = hub("DXB");
        project.hubOpened(opened(dxb, T0));

        assertThat(project.hubOpened(opened(dxb, T0))).isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(query.getHubs(player)).containsExactly(dxb);
    }

    @Test
    void anOlderOpenReplayedLaterIsStale() {
        HomeHub dxb = hub("DXB");
        HomeHub corrected = new HomeHub(dxb.id(), player, new Iata("DXB"), new Coordinates(25.25, 55.36));
        project.hubOpened(opened(corrected, T0.plusSeconds(10)));

        assertThat(project.hubOpened(opened(dxb, T0))).isEqualTo(ProjectionOutcome.STALE_EVENT);
        assertThat(query.getHubs(player)).containsExactly(corrected);
        assertThat(repository.saves).isEqualTo(1);
    }
}
