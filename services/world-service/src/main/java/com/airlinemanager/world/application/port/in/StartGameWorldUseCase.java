package com.airlinemanager.world.application.port.in;

/**
 * Starts the game clock if it has not been started. Idempotent and safe to run on every start-up
 * of every replica: the world is started exactly once.
 */
public interface StartGameWorldUseCase {

    Outcome startIfAbsent(StartGameWorldCommand command);

    enum Outcome {
        STARTED,
        /** The world was already started; its clock settings are kept (the command is ignored). */
        ALREADY_STARTED
    }
}
