package com.airlinemanager.banking.adapter.in.web;

import jakarta.validation.constraints.NotNull;

/** {@code POST /api/banking/loans/{loanId}/shorten}. */
record ShortenRequest(@NotNull Integer weeks) {
}
