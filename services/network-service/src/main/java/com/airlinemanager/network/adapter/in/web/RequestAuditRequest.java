package com.airlinemanager.network.adapter.in.web;

import jakarta.validation.constraints.NotBlank;

/** {@code POST /api/network/audits} body: the hub {@code from} and the destination {@code to} (IATA, lower case accepted). */
record RequestAuditRequest(@NotBlank String from, @NotBlank String to) {
}
