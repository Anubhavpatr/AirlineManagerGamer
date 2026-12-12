package com.airlinemanager.banking.domain.model;

/** A repayment the player asked for: {@code PENDING}, {@code PAID}, {@code REJECTED} (no funds) or {@code CANCELLED} (timeout). */
public enum RepaymentStatus { PENDING, PAID, REJECTED, CANCELLED }
