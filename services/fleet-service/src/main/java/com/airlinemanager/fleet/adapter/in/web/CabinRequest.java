package com.airlinemanager.fleet.adapter.in.web;

import jakarta.validation.constraints.NotNull;

/** {@code PUT /api/fleet/aircraft/{id}/cabin} body: seats per class. The cabin rule is checked by the domain. */
record CabinRequest(@NotNull Integer economy, @NotNull Integer business, @NotNull Integer first) {
}
