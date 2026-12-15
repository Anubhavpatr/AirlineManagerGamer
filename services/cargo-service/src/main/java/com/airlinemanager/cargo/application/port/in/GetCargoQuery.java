package com.airlinemanager.cargo.application.port.in;

import com.airlinemanager.cargo.domain.model.CargoDay;
import com.airlinemanager.cargo.domain.model.PlayerId;

import java.util.List;

/** What the Cargo page reads. */
public interface GetCargoQuery {

    CargoView cargo(PlayerId playerId);

    CargoServicesView services(PlayerId playerId);

    /** The newest {@code days} settled days, newest first. */
    List<CargoDay> results(PlayerId playerId, int days);
}
