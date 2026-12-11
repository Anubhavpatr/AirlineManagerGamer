package com.airlinemanager.world.application.port.in;

import java.time.Instant;

/** The game clock as read now: current game time and game seconds per real second. */
public record GameClockView(Instant now, int speed) {
}
