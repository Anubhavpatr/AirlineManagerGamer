package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.AuditResult;
import com.airlinemanager.network.domain.model.AuditStatus;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.RouteAudit;

import java.time.Instant;

/**
 * Read view of an audit (ADR 0015).
 *
 * @param cost         the fee, whole CASH units
 * @param cancelReason {@code null} unless {@code CANCELLED}
 * @param completedAt  {@code null} until {@code COMPLETED}
 * @param result       {@code null} until {@code COMPLETED}
 */
public record AuditView(AuditId auditId, Iata from, Iata to, AuditStatus status, long cost, String cancelReason,
                        Instant requestedAt, Instant completedAt, AuditResult result) {

    public static AuditView of(RouteAudit audit) {
        return new AuditView(audit.id(), audit.origin().iata(), audit.destination().iata(), audit.status(),
                audit.cost().amount(), audit.cancelReason().map(CancelReason::code).orElse(null),
                audit.requestedAt(), audit.completedAt().orElse(null), audit.result().orElse(null));
    }
}
