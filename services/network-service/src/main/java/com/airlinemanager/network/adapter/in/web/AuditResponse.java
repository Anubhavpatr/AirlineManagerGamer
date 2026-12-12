package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.network.application.port.in.AuditView;
import com.airlinemanager.network.domain.model.AuditResult;

/**
 * One audit (ADR 0015). {@code status}: {@code PENDING_PAYMENT | COMPLETED | CANCELLED};
 * {@code result} is {@code null} until {@code COMPLETED}. Times ISO-8601 UTC.
 */
record AuditResponse(String auditId, String from, String to, String status, long cost, String cancelReason,
                     String requestedAt, String completedAt, Result result) {

    /**
     * Demand is passengers per game week, each way; prices whole CASH units; {@code trafficStars} and
     * {@code taxPerFlight} are the destination's.
     */
    record Result(long distanceKm, int routeCategory, int trafficStars, long taxPerFlight, long demandEconomy,
                  long demandBusiness, long demandFirst, long grossPrice, int discountPercent, long price) {

        static Result from(AuditResult r) {
            return new Result(r.distanceKm(), r.routeCategory(), r.trafficStars(), r.taxPerFlight(),
                    r.demand().economy(), r.demand().business(), r.demand().first(),
                    r.quote().grossPrice().amount(), r.quote().discountPercent(), r.quote().price().amount());
        }
    }

    static AuditResponse from(AuditView a) {
        return new AuditResponse(a.auditId().toString(), a.from().code(), a.to().code(), a.status().name(), a.cost(),
                a.cancelReason(), a.requestedAt().toString(), a.completedAt() == null ? null : a.completedAt().toString(),
                a.result() == null ? null : Result.from(a.result()));
    }
}
