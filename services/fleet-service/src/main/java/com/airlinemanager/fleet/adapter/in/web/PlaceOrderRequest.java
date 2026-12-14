package com.airlinemanager.fleet.adapter.in.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * {@code POST /api/fleet/orders} body (ADR 0039). A missing {@code quantity} is {@code fleet.invalid_quantity}
 * (checked by the domain, not by bean validation, so the code is stable).
 */
record PlaceOrderRequest(@NotBlank String modelId, @NotNull Integer economy, @NotNull Integer business,
                         @NotNull Integer first, Integer quantity) {
}
