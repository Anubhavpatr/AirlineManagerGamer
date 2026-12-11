package com.airlinemanager.network.adapter.in.web;

import jakarta.validation.constraints.NotBlank;

/** {@code POST /api/network/routes} body: two IATA codes (lower case accepted). */
record OpenRouteRequest(@NotBlank String from, @NotBlank String to) {
}
