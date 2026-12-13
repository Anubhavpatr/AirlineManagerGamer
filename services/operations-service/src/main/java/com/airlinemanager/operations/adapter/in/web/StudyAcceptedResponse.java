package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.application.port.in.StudyView;

/**
 * {@code 202} of a study request: it waits for its fee. {@code cost} is the fee debited; round 8 (additive,
 * ADR 0028): {@code baseCost} before the research discount and {@code discountPercent}.
 */
record StudyAcceptedResponse(String studyId, String status, long cost, long baseCost, int discountPercent) {

    static StudyAcceptedResponse from(StudyView v) {
        return new StudyAcceptedResponse(v.study().id().toString(), v.study().status().name(), v.study().cost(),
                v.study().baseCost(), v.study().discountPercent());
    }
}
