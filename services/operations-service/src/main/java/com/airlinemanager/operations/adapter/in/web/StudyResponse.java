package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.application.port.in.StudyView;
import com.airlinemanager.operations.domain.model.MarketStudy;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.StudyResult;

import java.time.LocalDate;

/**
 * {@code GET /api/operations/studies/{studyId}}. {@code gameDay}, {@code ageGameDays} and {@code result}
 * are null until {@code COMPLETED}. {@code result} is an {@link EstimateDto} for a simulation and an
 * {@link AuditDto} for an audit. {@code routeId}, {@code from}, {@code to} are additive context; round 8 adds
 * {@code baseCost} (fee before the research discount) and {@code discountPercent} (ADR 0028).
 */
record StudyResponse(String studyId, String kind, String status, long cost, LocalDate gameDay, Long ageGameDays,
                     Object result, String routeId, String from, String to, long baseCost, int discountPercent) {

    /** Audit result: per class the ideal fare, weekly demand each way, demand per day and weekly turnover (both legs). */
    record AuditDto(long distanceKm, PerClassDto<StudyResult.AuditFigures> classes) {
    }

    static StudyResponse from(StudyView v) {
        MarketStudy s = v.study();
        Object result = switch (v.result()) {
            case null -> null;
            case StudyResult.Simulation sim -> EstimateDto.from(sim.estimate());
            case StudyResult.Audit audit -> new AuditDto(audit.distanceKm(), PerClassDto.of(audit.classes()));
        };
        return new StudyResponse(s.id().toString(), s.kind().name(), s.status().name(), s.cost(), v.gameDay(),
                v.ageGameDays(), result, s.routeId().map(RouteId::toString).orElse(null), s.from().code(),
                s.to().code(), s.baseCost(), s.discountPercent());
    }
}
