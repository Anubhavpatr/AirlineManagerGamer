package com.airlinemanager.operations.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.operations.application.port.in.StudyView;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.MarketStudyRepository;
import com.airlinemanager.operations.domain.model.AirportSnapshot;
import com.airlinemanager.operations.domain.model.GameCalendar;
import com.airlinemanager.operations.domain.model.MarketStudy;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.StudyId;
import com.airlinemanager.operations.domain.model.StudyPricing;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/** The transactional half of an audit request: the new study and its fee request. No lock (new row). */
public class AuditRequester {

    private final MarketStudyRepository studies;
    private final DomainEventPublisher eventPublisher;
    private final GameClockRepository clocks;
    private final StudyPricing pricing;
    private final Clock clock;

    public AuditRequester(MarketStudyRepository studies, DomainEventPublisher eventPublisher, GameClockRepository clocks,
                          StudyPricing pricing, Clock clock) {
        this.studies = studies;
        this.eventPublisher = eventPublisher;
        this.clocks = clocks;
        this.pricing = pricing;
        this.clock = clock;
    }

    @Transactional
    public StudyView request(PlayerId playerId, AirportSnapshot from, AirportSnapshot to) {
        Instant now = clock.instant();
        MarketStudy study = MarketStudy.requestAudit(StudyId.newId(), playerId, from, to, pricing, RequestId.newId(), now);
        studies.save(study);
        eventPublisher.publish(study.pullDomainEvents());
        return StudyView.of(study, GameCalendar.dayOf(clocks.current().gameTimeAt(now)));
    }
}
