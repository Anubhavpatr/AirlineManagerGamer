package com.airlinemanager.operations.adapter.in.web;

import jakarta.validation.constraints.NotNull;

/** {@code PUT /api/operations/spending} body; the range is checked by the domain ({@code operations.spending_out_of_range}). */
record SpendingRequest(@NotNull Integer level) {
}
