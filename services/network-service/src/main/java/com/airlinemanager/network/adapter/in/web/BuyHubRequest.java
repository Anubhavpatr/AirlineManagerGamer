package com.airlinemanager.network.adapter.in.web;

import jakarta.validation.constraints.NotBlank;

/** {@code POST /api/network/hubs} body: one IATA code (lower case accepted). */
record BuyHubRequest(@NotBlank String iata) {
}
