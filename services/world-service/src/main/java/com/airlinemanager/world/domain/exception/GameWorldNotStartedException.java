package com.airlinemanager.world.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The game clock has not been started yet (only possible before the service's first start-up completes). */
public class GameWorldNotStartedException extends DomainException {

    public static final String CODE = "world.not_started";

    public GameWorldNotStartedException() {
        super(CODE, "The game world has not been started yet");
    }
}
