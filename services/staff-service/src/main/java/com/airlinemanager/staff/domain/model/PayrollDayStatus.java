package com.airlinemanager.staff.domain.model;

/** Where a game day's payroll debit stands. */
public enum PayrollDayStatus {
    PENDING,
    PAID,
    /** The wallet refused it: its amount was carried into the next day's request. */
    REJECTED
}
