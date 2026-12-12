package com.airlinemanager.banking.adapter.in.web;

/** {@code 202} of a repayment: the wallet's debit is pending. */
record RepaymentAcceptedResponse(String loanId, String requestId) {
}
