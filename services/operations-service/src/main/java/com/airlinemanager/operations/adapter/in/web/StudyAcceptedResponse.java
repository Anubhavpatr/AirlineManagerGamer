package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.application.port.in.StudyView;

/** {@code 202} of a study request: it waits for its fee. */
record StudyAcceptedResponse(String studyId, String status, long cost) {

    static StudyAcceptedResponse from(StudyView v) {
        return new StudyAcceptedResponse(v.study().id().toString(), v.study().status().name(), v.study().cost());
    }
}
