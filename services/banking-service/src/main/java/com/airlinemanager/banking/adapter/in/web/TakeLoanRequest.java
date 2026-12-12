package com.airlinemanager.banking.adapter.in.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** {@code POST /api/banking/loans}: request shape only; the domain checks the values. */
record TakeLoanRequest(@NotBlank String bankId, @NotNull Long principal, @NotNull Integer termWeeks) {
}
