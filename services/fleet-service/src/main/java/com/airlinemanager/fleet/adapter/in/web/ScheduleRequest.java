package com.airlinemanager.fleet.adapter.in.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * {@code PUT /api/fleet/aircraft/{id}/schedule} body: the whole week. {@code departures} are minutes
 * of the week ({@code 0..10079}, Monday 00:00 = 0), any order; the domain judges them so the stable
 * codes {@code fleet.invalid_schedule} and {@code fleet.schedule_overlap} come back.
 */
record ScheduleRequest(@NotBlank String routeId, @NotNull List<Integer> departures) {
}
