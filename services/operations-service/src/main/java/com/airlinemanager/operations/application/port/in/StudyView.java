package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.MarketStudy;
import com.airlinemanager.operations.domain.model.StudyResult;

import java.time.LocalDate;

/** A study as the player sees it; {@code gameDay}, {@code ageGameDays} and {@code result} are null until completed. */
public record StudyView(MarketStudy study, LocalDate gameDay, Long ageGameDays, StudyResult result) {

    public static StudyView of(MarketStudy study, LocalDate today) {
        return new StudyView(study, study.gameDay().orElse(null), study.ageGameDays(today).orElse(null),
                study.result().orElse(null));
    }
}
