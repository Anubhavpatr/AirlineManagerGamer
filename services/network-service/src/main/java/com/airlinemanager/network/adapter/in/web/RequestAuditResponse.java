package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.network.application.port.in.AuditView;

/** {@code 202} answer to {@code POST /api/network/audits}. {@code cost}: the fee, whole CASH units. */
record RequestAuditResponse(String auditId, String status, long cost) {

    static RequestAuditResponse from(AuditView audit) {
        return new RequestAuditResponse(audit.auditId().toString(), audit.status().name(), audit.cost());
    }
}
