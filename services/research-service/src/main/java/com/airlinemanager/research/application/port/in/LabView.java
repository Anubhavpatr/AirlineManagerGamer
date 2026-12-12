package com.airlinemanager.research.application.port.in;

import java.time.LocalDate;

/** {@code GET /api/research/lab}: today's rate and amount range, and whether today's conversion is used. */
public record LabView(LocalDate gameDay, int ratePerMille, long minRp, long maxRp, boolean convertedToday) {
}
