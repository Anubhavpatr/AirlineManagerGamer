package com.airlinemanager.banking.adapter.in.web;

import jakarta.validation.constraints.NotNull;

/** {@code POST /api/banking/loans/{loanId}/extend} (round 10, B2). */
record ExtendRequest(@NotNull Integer weeks) {
}
