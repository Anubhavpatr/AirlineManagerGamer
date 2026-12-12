package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.network.application.port.in.RouteView;

/**
 * {@code 202} answer to {@code POST /api/network/routes}. {@code cost}: whole CASH units, what the
 * player pays; {@code grossCost} and {@code discountPercent}: the price before the hub discount and
 * the discount (ADR 0015).
 */
record OpenRouteResponse(String routeId, String status, long cost, long grossCost, int discountPercent) {

    static OpenRouteResponse from(RouteView route) {
        return new OpenRouteResponse(route.routeId().toString(), route.status().name(), route.cost(),
                route.grossCost(), route.discountPercent());
    }
}
