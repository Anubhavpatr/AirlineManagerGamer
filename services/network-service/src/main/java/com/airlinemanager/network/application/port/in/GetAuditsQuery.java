package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;

import java.util.List;

/** A player's own audits. Another player's audit is "not found". */
public interface GetAuditsQuery {

    /** The player's audits, newest first; {@code from} and {@code to} filter when not {@code null}. */
    List<AuditView> listAudits(PlayerId playerId, Iata from, Iata to);

    /** @throws com.airlinemanager.network.domain.exception.AuditNotFoundException unknown, or not the player's */
    AuditView getAudit(PlayerId playerId, AuditId auditId);
}
