package com.airlinemanager.world.adapter.in.web;

import com.airlinemanager.world.application.port.in.GameClockView;

import java.time.temporal.ChronoUnit;

/** Same shape as the Home screen's {@code gameTime} block: ISO-8601 UTC game time, whole seconds. */
record ClockResponse(String now, int speed) {

    static ClockResponse from(GameClockView clock) {
        return new ClockResponse(clock.now().truncatedTo(ChronoUnit.SECONDS).toString(), clock.speed());
    }
}
