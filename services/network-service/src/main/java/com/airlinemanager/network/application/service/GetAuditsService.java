package com.airlinemanager.network.application.service;

import com.airlinemanager.network.application.port.in.AuditView;
import com.airlinemanager.network.application.port.in.GetAuditsQuery;
import com.airlinemanager.network.application.port.out.RouteAuditRepository;
import com.airlinemanager.network.domain.exception.AuditNotFoundException;
import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public class GetAuditsService implements GetAuditsQuery {

    private final RouteAuditRepository audits;

    public GetAuditsService(RouteAuditRepository audits) {
        this.audits = audits;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AuditView> listAudits(PlayerId playerId, Iata from, Iata to) {
        return audits.findByPlayer(playerId, from, to).stream().map(AuditView::of).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AuditView getAudit(PlayerId playerId, AuditId auditId) {
        return audits.findById(auditId)
                .filter(audit -> audit.isOwnedBy(playerId))
                .map(AuditView::of)
                .orElseThrow(() -> new AuditNotFoundException(auditId.toString()));
    }
}
