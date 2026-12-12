package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.GetStudyQuery;
import com.airlinemanager.operations.application.port.in.StudyView;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.MarketStudyRepository;
import com.airlinemanager.operations.domain.exception.StudyNotFoundException;
import com.airlinemanager.operations.domain.model.GameCalendar;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.StudyId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/** One of the player's studies, with its age in game days. */
public class GetStudyService implements GetStudyQuery {

    private final MarketStudyRepository studies;
    private final GameClockRepository clocks;
    private final Clock clock;

    public GetStudyService(MarketStudyRepository studies, GameClockRepository clocks, Clock clock) {
        this.studies = studies;
        this.clocks = clocks;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public StudyView getStudy(PlayerId playerId, StudyId studyId) {
        return studies.findById(studyId)
                .filter(s -> s.isOwnedBy(playerId))
                .map(s -> StudyView.of(s, GameCalendar.dayOf(clocks.current().gameTimeAt(clock.instant()))))
                .orElseThrow(() -> new StudyNotFoundException(studyId));
    }
}
