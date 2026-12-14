package com.airlinemanager.staff.adapter.out.messaging;

/** Payloads v1 this service writes (frozen, round 10 brief, A). Instants ISO UTC; money in whole CASH. */
public final class StaffPayloads {

    private StaffPayloads() {
    }

    /** {@code staff.WorkforceChanged} v1 on {@code staff.workforce.events.v1}. */
    public record WorkforceChangedPayloadV1(String playerId, int jobs, int agencyWorkers, int permanentWorkers,
                                            int idleWorkers, long dailyPayroll, String changedAt) {
    }

    /**
     * Our copy of the Wallet context's {@code MoneyRequestV1}: {@code wallet.DebitRequested} v1 and
     * {@code wallet.CreditRequested} v1 (ADR 0006). Reasons: {@code staff.hiring}, {@code staff.payroll},
     * {@code staff.refund}.
     */
    public record MoneyRequestPayloadV1(String requestId, String playerId, String currency, long amount,
                                        String reason) {
    }
}
