package com.airlinemanager.research.adapter.in.web;

import com.airlinemanager.research.domain.model.RequestId;
import com.airlinemanager.research.domain.model.StartOutcome;

/**
 * {@code 202} of {@code POST /api/research/{researchId}/start}: {@code PAYMENT_PENDING} with the debit's
 * {@code requestId}; a free (bonus) research answers {@code IN_PROGRESS} and {@code requestId: null}.
 */
record StartResponse(String researchId, String requestId, String status) {

    static StartResponse from(StartOutcome o) {
        return new StartResponse(o.researchId().value(), o.request().map(RequestId::toString).orElse(null),
                o.status().name());
    }
}
