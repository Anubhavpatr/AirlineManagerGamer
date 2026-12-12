package com.airlinemanager.research.adapter.in.web;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.research.application.port.in.GetLabQuery;
import com.airlinemanager.research.application.port.in.GetResearchQuery;
import com.airlinemanager.research.application.port.in.RequestLabConversionUseCase;
import com.airlinemanager.research.application.port.in.StartResearchUseCase;
import com.airlinemanager.research.domain.exception.LabConversionNotFoundException;
import com.airlinemanager.research.domain.exception.ResearchNotFoundException;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.ResearchId;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Research HTTP API (frozen contract, round 8 brief section A). The player id comes only from the
 * validated JWT ({@code sub}); another player's conversion answers 404. The literal {@code /lab} paths win
 * over {@code /{researchId}}.
 */
@RestController
@RequestMapping("/api/research")
class ResearchController {

    private final GetResearchQuery getResearch;
    private final StartResearchUseCase startResearch;
    private final GetLabQuery getLab;
    private final RequestLabConversionUseCase convert;

    ResearchController(GetResearchQuery getResearch, StartResearchUseCase startResearch, GetLabQuery getLab,
                       RequestLabConversionUseCase convert) {
        this.getResearch = getResearch;
        this.startResearch = startResearch;
        this.getLab = getLab;
        this.convert = convert;
    }

    @GetMapping
    OverviewResponse overview(@AuthenticationPrincipal Jwt jwt) {
        return OverviewResponse.from(getResearch.overview(player(jwt)));
    }

    @GetMapping("/lab")
    LabResponse lab(@AuthenticationPrincipal Jwt jwt) {
        return LabResponse.from(getLab.lab(player(jwt)));
    }

    /** {@code 202}: the conversion waits for the R$ debit, then the CASH credit. */
    @PostMapping("/lab/conversions")
    @ResponseStatus(HttpStatus.ACCEPTED)
    ConversionAcceptedResponse convert(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ConversionRequest request) {
        return ConversionAcceptedResponse.from(convert.convert(player(jwt), request.rp()));
    }

    @GetMapping("/lab/conversions/{conversionId}")
    ConversionResponse conversion(@AuthenticationPrincipal Jwt jwt, @PathVariable String conversionId) {
        return ConversionResponse.from(getLab.conversion(player(jwt), conversionId(conversionId)));
    }

    @GetMapping("/{researchId}")
    ItemResponse item(@AuthenticationPrincipal Jwt jwt, @PathVariable String researchId) {
        return ItemResponse.from(getResearch.item(player(jwt), researchId(researchId)));
    }

    /** {@code 202}: the research waits for its R$ debit (a free one runs at once). */
    @PostMapping("/{researchId}/start")
    @ResponseStatus(HttpStatus.ACCEPTED)
    StartResponse start(@AuthenticationPrincipal Jwt jwt, @PathVariable String researchId) {
        return StartResponse.from(startResearch.start(player(jwt), researchId(researchId)));
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }

    /** A malformed id cannot name a research: same answer as an unknown one. */
    private static ResearchId researchId(String raw) {
        try {
            return ResearchId.of(raw);
        } catch (InvariantViolationException e) {
            throw new ResearchNotFoundException(raw);
        }
    }

    private static ConversionId conversionId(String raw) {
        try {
            return ConversionId.of(raw);
        } catch (InvariantViolationException e) {
            throw new LabConversionNotFoundException(raw);
        }
    }
}
