package com.airlinemanager.world.application;

import com.airlinemanager.world.application.InMemoryFakes.InMemoryGameWorldRepository;
import com.airlinemanager.world.application.InMemoryFakes.RecordingDomainEventPublisher;
import com.airlinemanager.world.application.port.in.GameClockView;
import com.airlinemanager.world.application.port.in.StartGameWorldCommand;
import com.airlinemanager.world.application.port.in.StartGameWorldUseCase.Outcome;
import com.airlinemanager.world.application.service.GetGameClockService;
import com.airlinemanager.world.application.service.StartGameWorldService;
import com.airlinemanager.world.domain.event.GameWorldStarted;
import com.airlinemanager.world.domain.exception.GameWorldNotStartedException;
import com.airlinemanager.world.domain.model.GameSpeed;
import com.airlinemanager.world.domain.model.GameWorldId;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GameClockServicesTest {

    static final Instant REAL_START = Instant.parse("2026-12-11T04:00:00Z");
    static final Instant EPOCH = Instant.parse("2066-01-01T00:00:00Z");
    static final StartGameWorldCommand SPEED_60 = new StartGameWorldCommand(EPOCH, new GameSpeed(60));

    final InMemoryGameWorldRepository worlds = new InMemoryGameWorldRepository();
    final RecordingDomainEventPublisher publisher = new RecordingDomainEventPublisher();

    StartGameWorldService startAt(Instant now) {
        return new StartGameWorldService(worlds, publisher, Clock.fixed(now, ZoneOffset.UTC));
    }

    GetGameClockService clockAt(Instant now) {
        return new GetGameClockService(worlds, Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void firstStartCreatesTheWorldAndPublishesGameWorldStarted() {
        assertThat(startAt(REAL_START).startIfAbsent(SPEED_60)).isEqualTo(Outcome.STARTED);

        assertThat(worlds.locks).containsExactly("start:main");
        assertThat(worlds.worlds.get(GameWorldId.MAIN).startedAt()).isEqualTo(REAL_START);
        assertThat(publisher.published).singleElement().isInstanceOf(GameWorldStarted.class);
    }

    @Test
    void laterStartsKeepTheRunningClockEvenWithOtherSettings() {
        startAt(REAL_START).startIfAbsent(SPEED_60);

        Outcome again = startAt(REAL_START.plusSeconds(3_600))
                .startIfAbsent(new StartGameWorldCommand(Instant.parse("2100-01-01T00:00:00Z"), new GameSpeed(1)));

        assertThat(again).isEqualTo(Outcome.ALREADY_STARTED);
        assertThat(publisher.published).hasSize(1);
        assertThat(worlds.worlds.get(GameWorldId.MAIN).speed().factor()).isEqualTo(60);
        assertThat(worlds.worlds.get(GameWorldId.MAIN).startedAt()).isEqualTo(REAL_START);
    }

    @Test
    void clockShowsGameTimeNowAndSpeed() {
        startAt(REAL_START).startIfAbsent(SPEED_60);

        GameClockView clock = clockAt(REAL_START.plusSeconds(90)).getClock();

        assertThat(clock.now()).isEqualTo(Instant.parse("2066-01-01T01:30:00Z"));
        assertThat(clock.speed()).isEqualTo(60);
    }

    @Test
    void clockBeforeTheWorldStartedIsAnError() {
        assertThatThrownBy(() -> clockAt(REAL_START).getClock())
                .isInstanceOf(GameWorldNotStartedException.class)
                .hasFieldOrPropertyWithValue("code", "world.not_started");
    }
}
