package com.airlinemanager.homeview.adapter.in.messaging;

/** What this service knows about the Operations context's published language (ADR 0023). Our own copy. */
public final class OperationsEvents {

    public static final String RESULT_TOPIC = "operations.result.events.v1";
    public static final String DAILY_RESULT_SETTLED = "operations.DailyResultSettled";
    public static final String DAILY_RESULT_UNPAID = "operations.DailyResultUnpaid";

    private OperationsEvents() {
    }
}
