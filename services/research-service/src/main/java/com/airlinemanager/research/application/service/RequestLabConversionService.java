package com.airlinemanager.research.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.research.application.port.in.RequestLabConversionUseCase;
import com.airlinemanager.research.application.port.out.GameClockRepository;
import com.airlinemanager.research.application.port.out.LabConversionRepository;
import com.airlinemanager.research.application.port.out.PlayerResearchRepository;
import com.airlinemanager.research.application.port.out.ResearchCatalogue;
import com.airlinemanager.research.domain.exception.LabLimitException;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.LabConversion;
import com.airlinemanager.research.domain.model.LabLimits;
import com.airlinemanager.research.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Starts a Lab conversion. Lock order: the advisory xact lock {@code research.lab:<playerId>} (then,
 * profile missing only, {@code research.cursor:<playerId>} and the inserts); the Lab level is a plain
 * read of the player's profile. The partial unique index {@code ux_lab_conversion_day} backstops the
 * one-per-day check.
 */
public class RequestLabConversionService implements RequestLabConversionUseCase {

    private final LabConversionRepository conversions;
    private final PlayerResearchRepository researches;
    private final ProfileOpener opener;
    private final ResearchCatalogue catalogue;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final LabLimits limits;
    private final Clock clock;

    public RequestLabConversionService(LabConversionRepository conversions, PlayerResearchRepository researches,
                                       ProfileOpener opener, ResearchCatalogue catalogue, GameClockRepository clocks,
                                       DomainEventPublisher eventPublisher, LabLimits limits, Clock clock) {
        this.conversions = conversions;
        this.researches = researches;
        this.opener = opener;
        this.catalogue = catalogue;
        this.clocks = clocks;
        this.eventPublisher = eventPublisher;
        this.limits = limits;
        this.clock = clock;
    }

    @Override
    @Transactional
    public LabConversion convert(PlayerId playerId, long rp) {
        Instant now = clock.instant();
        LocalDate today = GameDays.todayOrEpoch(clocks, clock);
        conversions.lockForCreation(playerId);
        if (conversions.hasLiveConversionOn(playerId, today)) {
            throw new LabLimitException(today);
        }
        int labLevel = researches.find(playerId).map(r -> r.totals(catalogue.tree()).labLevel()).orElse(0);
        LabConversion conversion = LabConversion.request(ConversionId.newId(), playerId, today, rp, labLevel, limits, now);
        opener.openIfAbsent(playerId, now);
        conversions.save(conversion);
        eventPublisher.publish(conversion.pullDomainEvents());
        return conversion;
    }
}
