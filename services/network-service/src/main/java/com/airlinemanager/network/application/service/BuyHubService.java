package com.airlinemanager.network.application.service;

import com.airlinemanager.network.application.port.in.BuyHubCommand;
import com.airlinemanager.network.application.port.in.BuyHubUseCase;
import com.airlinemanager.network.application.port.in.HubView;
import com.airlinemanager.network.application.port.out.AirportCatalogue;
import com.airlinemanager.network.domain.exception.AirportNotFoundException;
import com.airlinemanager.network.domain.model.AirportProfile;

/** Looks the airport up in the World context outside any transaction, then hands over to {@link HubPurchaser}. */
public class BuyHubService implements BuyHubUseCase {

    private final AirportCatalogue airports;
    private final HubPurchaser purchaser;

    public BuyHubService(AirportCatalogue airports, HubPurchaser purchaser) {
        this.airports = airports;
        this.purchaser = purchaser;
    }

    @Override
    public HubView buy(BuyHubCommand command) {
        AirportProfile airport = airports.findByIata(command.iata())
                .orElseThrow(() -> new AirportNotFoundException(command.iata()));
        return purchaser.purchase(command.playerId(), airport);
    }
}
