package com.airlinemanager.cargo.application.port.in;

import com.airlinemanager.cargo.domain.model.PlayerId;

/** Sets a cargo service from the next game day. */
public interface ChangeCargoServiceUseCase {

    /**
     * @param serviceId as the client sent it
     * @param setting   {@code null} when the request had no whole number
     * @return the player's services after the change
     */
    CargoServicesView change(PlayerId playerId, String serviceId, Integer setting);
}
