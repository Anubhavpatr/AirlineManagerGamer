package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.network.application.port.in.RouteView;

/** {@code 202} answer to {@code POST /api/network/routes}. {@code cost}: whole CASH units. */
record OpenRouteResponse(String routeId, String status, long cost) {

    static OpenRouteResponse from(RouteView route) {
        return new OpenRouteResponse(route.routeId().toString(), route.status().name(), route.cost());
    }
}
