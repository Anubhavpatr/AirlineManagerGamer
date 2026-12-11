package com.airlinemanager.fleet.adapter.in.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** {@code POST /api/fleet/aircraft} body. */
record OrderAircraftRequest(@NotBlank String modelId, @NotNull Integer economy, @NotNull Integer business,
                            @NotNull Integer first) {
}
