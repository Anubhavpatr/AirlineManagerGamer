package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.HomeDashboard;
import com.airlinemanager.homeview.domain.model.PlayerId;

public interface GetHomeDashboardQuery {

    /** @throws com.airlinemanager.homeview.domain.exception.HomeDashboardNotReadyException */
    HomeDashboard getDashboard(PlayerId playerId);
}
