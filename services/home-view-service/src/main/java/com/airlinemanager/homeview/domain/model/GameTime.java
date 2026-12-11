package com.airlinemanager.homeview.domain.model;

import java.time.Instant;

/** The Home screen's {@code gameTime} section: game time now and game seconds per real second. */
public record GameTime(Instant now, int speed) {
}
