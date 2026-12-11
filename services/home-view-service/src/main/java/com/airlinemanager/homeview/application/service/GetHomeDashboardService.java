package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.GetHomeDashboardQuery;
import com.airlinemanager.homeview.application.port.out.HomeDashboardRepository;
import com.airlinemanager.homeview.domain.exception.HomeDashboardNotReadyException;
import com.airlinemanager.homeview.domain.model.HomeDashboard;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

public class GetHomeDashboardService implements GetHomeDashboardQuery {

    private final HomeDashboardRepository dashboards;

    public GetHomeDashboardService(HomeDashboardRepository dashboards) {
        this.dashboards = dashboards;
    }

    @Override
    @Transactional(readOnly = true)
    public HomeDashboard getDashboard(PlayerId playerId) {
        return dashboards.findById(playerId).orElseThrow(() -> new HomeDashboardNotReadyException(playerId));
    }
}
