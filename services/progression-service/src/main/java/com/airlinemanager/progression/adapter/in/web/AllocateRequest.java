package com.airlinemanager.progression.adapter.in.web;

import jakarta.validation.constraints.NotNull;

/** {@code POST /api/progression/characteristic-points}; the values are checked by the domain. */
record AllocateRequest(String characteristic, @NotNull Integer points) {
}
