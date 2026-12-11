package com.airlinemanager.homeview.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.homeview.domain.model.GameClock;
import com.airlinemanager.homeview.domain.model.GameTime;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GameClockTest {

    static final Instant EPOCH = Instant.parse("2066-01-01T00:00:00Z");
    static final Instant START = Instant.parse("2026-12-11T04:00:00Z");
    final GameClock clock = new GameClock(EPOCH, START, 60, START);

    @Test
    void gameTimeRunsSpeedTimesFasterFromTheEpoch() {
        assertThat(clock.timeAt(START)).isEqualTo(new GameTime(EPOCH, 60));
        assertThat(clock.timeAt(START.plusSeconds(90))).isEqualTo(new GameTime(Instant.parse("2066-01-01T01:30:00Z"), 60));
        assertThat(new GameClock(EPOCH, START, 1, START).timeAt(START.plusSeconds(90)).now()).isEqualTo(EPOCH.plusSeconds(90));
    }

    @Test
    void beforeTheStartTheClockStandsAtTheEpoch() {
        assertThat(clock.timeAt(START.minusSeconds(5)).now()).isEqualTo(EPOCH);
    }

    @Test
    void settingsFromALaterEventAreNewer() {
        assertThat(clock.isNewerThan(START.minusMillis(1))).isTrue();
        assertThat(clock.isNewerThan(START)).isFalse();
        assertThat(clock.isNewerThan(START.plusSeconds(1))).isFalse();
    }

    @Test
    void invariants() {
        assertThatThrownBy(() -> new GameClock(EPOCH, START, 0, START)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "home.invalid_game_clock");
        assertThatThrownBy(() -> new GameClock(null, START, 60, START)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new GameClock(EPOCH, null, 60, START)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new GameClock(EPOCH, START, 60, null)).isInstanceOf(InvariantViolationException.class);
    }
}
