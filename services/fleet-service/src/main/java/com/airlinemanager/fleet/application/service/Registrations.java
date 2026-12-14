package com.airlinemanager.fleet.application.service;

import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.Registration;

import java.util.random.RandomGenerator;

/**
 * A free registration for a new aircraft of a player. Call after {@link AircraftRepository#lockRegistrations}
 * in the same transaction (ADR 0001); the unique index is the backstop.
 */
final class Registrations {

    static final int MAX_ATTEMPTS = 50;

    private Registrations() {
    }

    static Registration free(AircraftRepository aircraft, PlayerId playerId, RandomGenerator random) {
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            Registration candidate = Registration.random(random);
            if (!aircraft.registrationExists(playerId, candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("No free registration found for player " + playerId);
    }
}
