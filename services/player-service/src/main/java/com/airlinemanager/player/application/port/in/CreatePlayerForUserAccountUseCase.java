package com.airlinemanager.player.application.port.in;

/** Reaction to {@code identity.UserRegistered}. Idempotent: safe to call again with the same event. */
public interface CreatePlayerForUserAccountUseCase {

    Outcome createPlayer(CreatePlayerForUserAccountCommand command);

    enum Outcome {
        CREATED,
        /** This event id was already processed: nothing done. */
        DUPLICATE_EVENT,
        /** A player with this id already exists: nothing done. */
        PLAYER_ALREADY_EXISTS
    }
}
