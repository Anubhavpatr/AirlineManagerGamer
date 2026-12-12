package com.airlinemanager.research.application.service;

import com.airlinemanager.research.application.port.in.GetLabQuery;
import com.airlinemanager.research.application.port.in.LabView;
import com.airlinemanager.research.application.port.out.GameClockRepository;
import com.airlinemanager.research.application.port.out.LabConversionRepository;
import com.airlinemanager.research.application.port.out.PlayerResearchRepository;
import com.airlinemanager.research.application.port.out.ResearchCatalogue;
import com.airlinemanager.research.domain.exception.LabConversionNotFoundException;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.LabConversion;
import com.airlinemanager.research.domain.model.LabLimits;
import com.airlinemanager.research.domain.model.LabRate;
import com.airlinemanager.research.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;

/** Read side of the Lab: plain reads, no locks. */
public class GetLabService implements GetLabQuery {

    private final LabConversionRepository conversions;
    private final PlayerResearchRepository researches;
    private final ResearchCatalogue catalogue;
    private final GameClockRepository clocks;
    private final LabLimits limits;
    private final Clock clock;

    public GetLabService(LabConversionRepository conversions, PlayerResearchRepository researches,
                         ResearchCatalogue catalogue, GameClockRepository clocks, LabLimits limits, Clock clock) {
        this.conversions = conversions;
        this.researches = researches;
        this.catalogue = catalogue;
        this.clocks = clocks;
        this.limits = limits;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public LabView lab(PlayerId playerId) {
        LocalDate today = GameDays.todayOrEpoch(clocks, clock);
        int labLevel = researches.find(playerId).map(r -> r.totals(catalogue.tree()).labLevel()).orElse(0);
        return new LabView(today, LabRate.perMille(today), limits.minRp(), limits.maxRp(labLevel),
                conversions.hasLiveConversionOn(playerId, today));
    }

    @Override
    @Transactional(readOnly = true)
    public LabConversion conversion(PlayerId playerId, ConversionId conversionId) {
        return conversions.findById(conversionId).filter(c -> c.isOwnedBy(playerId))
                .orElseThrow(() -> new LabConversionNotFoundException(conversionId));
    }
}
