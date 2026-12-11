package com.airlinemanager.fleet.adapter.in.web;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** {@code PUT /api/fleet/aircraft/{id}/assignment} body. */
record AssignmentRequest(@NotBlank String routeId, @NotNull @Min(1) Integer weeklyRotations) {
}
