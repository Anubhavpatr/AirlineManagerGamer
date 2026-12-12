package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No study of this player with that id (404); also another player's study. */
public class StudyNotFoundException extends DomainException {

    public static final String CODE = "operations.study_not_found";

    public StudyNotFoundException(Object studyId) {
        super(CODE, "No study " + studyId);
    }
}
