package com.airlinemanager.network.application.port.out;

import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.RouteAudit;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RouteAuditRepository {

    /** Plain read, no lock. */
    Optional<RouteAudit> findById(AuditId id);

    /** {@code SELECT … FOR UPDATE} (ADR 0001). */
    Optional<RouteAudit> findByIdForUpdate(AuditId id);

    /** The audit whose debit request id this is, locked with {@code PESSIMISTIC_WRITE}. */
    Optional<RouteAudit> findByDebitRequestIdForUpdate(RequestId requestId);

    /** The player's audits, newest first; {@code from} and {@code to} filter when not {@code null}. */
    List<RouteAudit> findByPlayer(PlayerId playerId, Iata from, Iata to);

    /** Ids of audits still {@code PENDING_PAYMENT} requested at or before {@code cutoff}, oldest first. */
    List<AuditId> findPendingRequestedAtOrBefore(Instant cutoff, int limit);

    RouteAudit save(RouteAudit audit);
}
