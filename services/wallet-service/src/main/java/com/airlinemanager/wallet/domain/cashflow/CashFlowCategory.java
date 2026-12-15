package com.airlinemanager.wallet.domain.cashflow;

import java.util.Map;

/**
 * The group a money movement belongs to on the cash-flow screen (ADR 0025). The wallet does not
 * interpret a {@code Reason} when it moves money. This is a read-side view of it, and
 * {@link #of(String)} is the only place that maps a reason to a category, for both the history and
 * the summary.
 *
 * <p>The mapping is stable: a reason keeps its category forever. A new reason is added to
 * {@link #KNOWN}. Until then it is {@link #OTHER}, never an error. The declaration order is the order
 * of the summary's {@code byCategory} list; a new category goes just before {@link #OTHER}, so the existing
 * ones keep their positions.
 *
 * <p>Round 8 (ADR 0028) adds {@link #LOANS} and {@link #RESEARCH}. Their refunds ({@code loan.refund},
 * {@code research.refund}) are listed by exact code and so belong to their own context's category, not to
 * {@link #REFUNDS}: both reasons are new in round 8, so no movement changes category.
 *
 * <p>Round 10 (ADR 0036) adds {@link #STAFF} for {@code staff.hiring} and {@code staff.payroll}; {@code staff.refund}
 * stays a {@link #REFUNDS} (brief B3). Round 12 (ADR 0041) adds {@code staff.training} to {@link #STAFF}.
 *
 * <p>Round 13 (ADR 0045) adds {@link #CARGO} for {@code cargo.revenue} and {@code cargo.loss}.
 */
public enum CashFlowCategory {

    /** Daily flight results from operations: {@code flight.revenue}, {@code flight.loss}. */
    FLIGHTS("flights"),
    /** Buying and selling aircraft: {@code aircraft.purchase}, {@code aircraft.sale}. */
    AIRCRAFT("aircraft"),
    /** Maintenance checks: {@code aircraft.check_a}, {@code aircraft.check_d}. */
    MAINTENANCE("maintenance"),
    /** Buying routes and hubs: {@code route.open}, {@code hub.purchase}. */
    NETWORK("network"),
    /** Paid audits and studies: {@code route.audit}, {@code route.study}. */
    STUDIES("studies"),
    /** Money given back for a payment that arrived too late: every {@code <x>.refund} not listed elsewhere. */
    REFUNDS("refunds"),
    /** Bank loans (round 8): {@code loan.disbursement}, {@code loan.installment}, {@code loan.repayment}, {@code loan.refund}. */
    LOANS("loans"),
    /** Research (round 8): {@code research.budget}, {@code research.purchase}, {@code research.refund}, {@code lab.convert}. */
    RESEARCH("research"),
    /** Staff (round 10): {@code staff.hiring}, {@code staff.payroll}; round 12: {@code staff.training}. Its refund {@code staff.refund} is a refund. */
    STAFF("staff"),
    /** Cargo (round 13): the daily cargo results, {@code cargo.revenue} and {@code cargo.loss}. */
    CARGO("cargo"),
    /** Anything else, including reasons this version does not know yet. */
    OTHER("other");

    static final String REFUND_SUFFIX = ".refund";

    /** Every reason an asker sends today (fleet, network, operations, banking, research, staff, cargo), by exact code. */
    static final Map<String, CashFlowCategory> KNOWN = Map.ofEntries(
            Map.entry("flight.revenue", FLIGHTS),
            Map.entry("flight.loss", FLIGHTS),
            Map.entry("aircraft.purchase", AIRCRAFT),
            Map.entry("aircraft.sale", AIRCRAFT),
            Map.entry("aircraft.check_a", MAINTENANCE),
            Map.entry("aircraft.check_d", MAINTENANCE),
            Map.entry("route.open", NETWORK),
            Map.entry("hub.purchase", NETWORK),
            Map.entry("route.audit", STUDIES),
            Map.entry("route.study", STUDIES),
            Map.entry("aircraft.refund", REFUNDS),
            Map.entry("route.refund", REFUNDS),
            Map.entry("hub.refund", REFUNDS),
            Map.entry("audit.refund", REFUNDS),
            Map.entry("study.refund", REFUNDS),
            Map.entry("loan.disbursement", LOANS),
            Map.entry("loan.installment", LOANS),
            Map.entry("loan.repayment", LOANS),
            Map.entry("loan.refund", LOANS),
            Map.entry("research.budget", RESEARCH),
            Map.entry("research.purchase", RESEARCH),
            Map.entry("research.refund", RESEARCH),
            Map.entry("lab.convert", RESEARCH),
            Map.entry("staff.hiring", STAFF),
            Map.entry("staff.payroll", STAFF),
            Map.entry("staff.training", STAFF),
            Map.entry("staff.refund", REFUNDS),
            Map.entry("cargo.revenue", CARGO),
            Map.entry("cargo.loss", CARGO));

    private final String code;

    CashFlowCategory(String code) {
        this.code = code;
    }

    /** The lowercase code clients see, e.g. {@code flights}. Never change a published code. */
    public String code() {
        return code;
    }

    /** Total: every reason, known, unknown, blank or null, has exactly one category. */
    public static CashFlowCategory of(String reason) {
        if (reason == null) {
            return OTHER;
        }
        CashFlowCategory known = KNOWN.get(reason);
        if (known != null) {
            return known;
        }
        return reason.endsWith(REFUND_SUFFIX) && reason.length() > REFUND_SUFFIX.length() ? REFUNDS : OTHER;
    }
}
