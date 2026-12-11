package com.airlinemanager.world.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.world.domain.event.GameWorldStarted;
import com.airlinemanager.world.domain.model.GameSpeed;
import com.airlinemanager.world.domain.model.GameWorld;
import com.airlinemanager.world.domain.model.GameWorldId;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GameWorldTest {

    static final Instant EPOCH = Instant.parse("2066-01-01T00:00:00Z");
    static final Instant REAL_START = Instant.parse("2026-12-11T04:00:00Z");

    GameWorld world(int speed) {
        return GameWorld.restore(GameWorldId.MAIN, EPOCH, REAL_START, new GameSpeed(speed));
    }

    @Test
    void startRecordsGameWorldStartedWithTheClockSettings() {
        GameWorld world = GameWorld.start(GameWorldId.MAIN, EPOCH, new GameSpeed(60), REAL_START);

        assertThat(world.startedAt()).isEqualTo(REAL_START);
        assertThat(world.pullDomainEvents()).singleElement().isInstanceOfSatisfying(GameWorldStarted.class, e -> {
            assertThat(e.worldId()).isEqualTo(GameWorldId.MAIN);
            assertThat(e.gameEpoch()).isEqualTo(EPOCH);
            assertThat(e.startedAt()).isEqualTo(REAL_START);
            assertThat(e.speed().factor()).isEqualTo(60);
            assertThat(e.occurredAt()).isEqualTo(REAL_START);
        });
    }

    @Test
    void restoreRecordsNoEvent() {
        assertThat(world(60).peekDomainEvents()).isEmpty();
    }

    @Test
    void atTheStartTheClockShowsTheEpoch() {
        assertThat(world(60).gameTimeAt(REAL_START)).isEqualTo(EPOCH);
    }

    @Test
    void oneRealMinuteAtSpeed60IsOneGameHour() {
        assertThat(world(60).gameTimeAt(REAL_START.plusSeconds(60))).isEqualTo(Instant.parse("2066-01-01T01:00:00Z"));
    }

    @Test
    void oneRealDayAtSpeed60IsSixtyGameDays() {
        assertThat(world(60).gameTimeAt(REAL_START.plus(Duration.ofDays(1))))
                .isEqualTo(EPOCH.plus(Duration.ofDays(60)));
    }

    @Test
    void speed1RunsInRealTime() {
        assertThat(world(1).gameTimeAt(REAL_START.plusSeconds(3_600))).isEqualTo(Instant.parse("2066-01-01T01:00:00Z"));
    }

    @Test
    void subSecondRealTimeIsScaledToo() {
        assertThat(world(60).gameTimeAt(REAL_START.plusMillis(500))).isEqualTo(EPOCH.plusSeconds(30));
    }

    @Test
    void beforeTheStartTheClockStandsAtTheEpoch() {
        assertThat(world(60).gameTimeAt(REAL_START.minusSeconds(10))).isEqualTo(EPOCH);
    }

    @Test
    void speedMustBeBetween1And86400() {
        assertThatThrownBy(() -> new GameSpeed(0)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_speed");
        assertThatThrownBy(() -> new GameSpeed(-60)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new GameSpeed(GameSpeed.MAX + 1)).isInstanceOf(InvariantViolationException.class);
        assertThat(new GameSpeed(GameSpeed.MAX).factor()).isEqualTo(86_400);
    }

    @Test
    void settingsAreRequired() {
        assertThatThrownBy(() -> GameWorld.start(GameWorldId.MAIN, null, new GameSpeed(60), REAL_START))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> GameWorld.start(GameWorldId.MAIN, EPOCH, null, REAL_START))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> world(60).gameTimeAt(null)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new GameWorldId(" ")).isInstanceOf(InvariantViolationException.class);
    }
}
