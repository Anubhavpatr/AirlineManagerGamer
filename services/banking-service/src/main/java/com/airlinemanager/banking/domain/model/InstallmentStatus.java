package com.airlinemanager.banking.domain.model;

/**
 * One installment attempt: {@code PENDING} until the wallet answers; {@code PAID}, {@code MISSED} (the
 * wallet refused it: penalty, retry the next game day) or {@code TIMED_OUT} (no answer in time: retry
 * the next game day without penalty; a late debit is refunded).
 */
public enum InstallmentStatus { PENDING, PAID, MISSED, TIMED_OUT }
