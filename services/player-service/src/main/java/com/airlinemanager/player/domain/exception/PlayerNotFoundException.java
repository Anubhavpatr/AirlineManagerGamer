package com.airlinemanager.player.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.player.domain.model.PlayerId;

/**
 * No player exists (yet) for this id. Right after registration this is expected for a moment:
 * the player is created asynchronously from {@code UserRegistered}.
 */
public class PlayerNotFoundException extends DomainException {

    public static final String CODE = "player.not_found";

    public PlayerNotFoundException(PlayerId id) {
        super(CODE, "No player exists for id " + id);
    }
}
