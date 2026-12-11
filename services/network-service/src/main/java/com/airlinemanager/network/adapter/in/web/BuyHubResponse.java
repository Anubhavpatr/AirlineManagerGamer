package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.network.application.port.in.HubView;

/** {@code 202} answer to {@code POST /api/network/hubs}: {@code status} is {@code ACTIVE} at once for a free hub. */
record BuyHubResponse(String hubId, String status, long price) {

    static BuyHubResponse from(HubView hub) {
        return new BuyHubResponse(hub.hubId().toString(), hub.status().name(), hub.price());
    }
}
