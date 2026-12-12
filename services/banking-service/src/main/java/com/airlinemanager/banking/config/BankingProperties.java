package com.airlinemanager.banking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * {@code app.banking.*} (ADR 0027): job timings only. The loan rules themselves are fixed in the domain
 * ({@code LoanRules}).
 *
 * @param installmentInterval    how often the installment job looks for due loans
 * @param paymentTimeout         real time a wallet request may stay unanswered before the timeout job acts
 * @param paymentTimeoutInterval how often the payment timeout job looks
 */
@ConfigurationProperties(prefix = "app.banking")
public record BankingProperties(Duration installmentInterval, Duration paymentTimeout,
                                Duration paymentTimeoutInterval) {
}
