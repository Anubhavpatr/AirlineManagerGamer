package com.airlinemanager.operations.adapter.in.web;

import jakarta.validation.constraints.NotBlank;

/** {@code POST /api/operations/audits}: the airport pair, IATA codes. */
record AuditRequest(@NotBlank String from, @NotBlank String to) {
}
