package com.airlinemanager.fleet.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** {@code POST /api/fleet/aircraft/{id}/checks} body: {@code A} or {@code D}. */
record CheckRequest(@NotNull @Pattern(regexp = "[AD]", message = "must be A or D") String type) {
}
