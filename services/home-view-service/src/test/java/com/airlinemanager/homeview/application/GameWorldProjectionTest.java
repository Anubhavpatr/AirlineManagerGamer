package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.homeview.application.port.in.GameWorldStartedFact;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.service.GetGameTimeService;
import com.airlinemanager.homeview.application.service.ProjectGameWorldService;
import com.airlinemanager.homeview.domain.model.GameTime;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GameWorldProjectionTest {

    static final Instant EPOCH = Instant.parse("2066-01-01T00:00:00Z");
    static final Instant START = Instant.parse("2026-12-11T04:00:00Z");

    final InMemoryGameClockRepository clocks = new InMemoryGameClockRepository();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final ProjectGameWorldService project = new ProjectGameWorldService(clocks, inbox);
    final GetGameTimeService gameTime = new GetGameTimeService(clocks, Clock.fixed(START.plusSeconds(60), ZoneOffset.UTC));

    static GameWorldStartedFact started(UUID eventId, Instant occurredAt, int speed) {
        return new GameWorldStartedFact(eventId, occurredAt, EPOCH, occurredAt, speed);
    }

    @Test
    void noGameTimeUntilTheWorldStartedEventArrives() {
        assertThat(gameTime.getGameTime()).isEmpty();
    }

    @Test
    void gameTimeIsComputedAtReadTimeFromTheCachedSettings() {
        assertThat(project.gameWorldStarted(started(UUID.randomUUID(), START, 60))).isEqualTo(ProjectionOutcome.APPLIED);

        assertThat(gameTime.getGameTime()).contains(new GameTime(Instant.parse("2066-01-01T01:00:00Z"), 60));
        assertThat(clocks.locks).isEqualTo(1);
    }

    @Test
    void duplicateIsDroppedBeforeLocking() {
        UUID eventId = UUID.randomUUID();
        project.gameWorldStarted(started(eventId, START, 60));

        assertThat(project.gameWorldStarted(started(eventId, START, 60))).isEqualTo(ProjectionOutcome.DUPLICATE_EVENT);
        assertThat(clocks.locks).isEqualTo(1);
        assertThat(clocks.saves).isEqualTo(1);
    }

    @Test
    void aLaterWorldReplacesTheSettingsAndAnOlderOneIsStale() {
        project.gameWorldStarted(started(UUID.randomUUID(), START, 60));
        assertThat(project.gameWorldStarted(started(UUID.randomUUID(), START.plusSeconds(10), 120)))
                .isEqualTo(ProjectionOutcome.APPLIED);

        assertThat(project.gameWorldStarted(started(UUID.randomUUID(), START.plusSeconds(5), 1)))
                .isEqualTo(ProjectionOutcome.STALE_EVENT);
        assertThat(clocks.clock.speed()).isEqualTo(120);
        assertThat(clocks.saves).isEqualTo(2);
    }
}
