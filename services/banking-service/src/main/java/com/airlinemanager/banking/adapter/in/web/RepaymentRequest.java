package com.airlinemanager.banking.adapter.in.web;

import jakarta.validation.constraints.NotNull;

/** {@code POST /api/banking/loans/{loanId}/repayments}. */
record RepaymentRequest(@NotNull Long amount) {
}
