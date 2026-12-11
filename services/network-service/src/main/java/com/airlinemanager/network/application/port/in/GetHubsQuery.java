package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;

import java.util.List;

/** A player's own hubs and hub quotes. Another player's hub is "not found". */
public interface GetHubsQuery {

    /** Every hub of the player, every status, oldest first. */
    List<HubView> listHubs(PlayerId playerId);

    /** @throws com.airlinemanager.network.domain.exception.HubNotFoundException unknown, or not the player's */
    HubView getHub(PlayerId playerId, HubId hubId);

    /**
     * The price of a hub at {@code iata} for this player now.
     *
     * @throws com.airlinemanager.network.domain.exception.AirportNotFoundException      unknown airport
     * @throws com.airlinemanager.network.domain.exception.AirportsUnavailableException world-service down
     */
    HubQuoteView quote(PlayerId playerId, Iata iata);
}
