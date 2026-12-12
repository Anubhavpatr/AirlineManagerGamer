package com.airlinemanager.fleet.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * {@code POST /api/fleet/aircraft/{id}/sale} body: the lowest value (whole CASH units) the player
 * accepts, normally the quote's {@code value} (ADR 0020).
 */
record SaleRequest(@NotNull @PositiveOrZero Long minValue) {
}
