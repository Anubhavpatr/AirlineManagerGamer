package com.airlinemanager.homeview.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.homeview.domain.model.PlayerId;

/**
 * Nothing has been projected for this player yet. Expected for a moment after registration: the
 * dashboard is built asynchronously from events. Clients retry briefly.
 */
public class HomeDashboardNotReadyException extends DomainException {

    public static final String CODE = "home.not_ready";

    public HomeDashboardNotReadyException(PlayerId id) {
        super(CODE, "The Home dashboard of player " + id + " is not ready yet");
    }
}
