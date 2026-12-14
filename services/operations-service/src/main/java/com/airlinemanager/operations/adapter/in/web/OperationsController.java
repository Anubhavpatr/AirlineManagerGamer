package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.operations.application.port.in.ChangeFaresUseCase;
import com.airlinemanager.operations.application.port.in.ChangeSpendingLevelUseCase;
import com.airlinemanager.operations.application.port.in.GetCharacteristicsQuery;
import com.airlinemanager.operations.application.port.in.GetMarketsQuery;
import com.airlinemanager.operations.application.port.in.GetResultsQuery;
import com.airlinemanager.operations.application.port.in.GetStudyQuery;
import com.airlinemanager.operations.application.port.in.RequestAuditUseCase;
import com.airlinemanager.operations.application.port.in.RequestSimulationUseCase;
import com.airlinemanager.operations.domain.exception.RouteMarketNotFoundException;
import com.airlinemanager.operations.domain.exception.StudyNotFoundException;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.StudyId;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The Operations HTTP API (frozen contract, round 7 brief section B). The player id comes only from the
 * validated JWT ({@code sub}); another player's route or study answers 404.
 */
@RestController
@RequestMapping("/api/operations")
class OperationsController {

    private final GetMarketsQuery getMarkets;
    private final ChangeFaresUseCase changeFares;
    private final RequestSimulationUseCase requestSimulation;
    private final RequestAuditUseCase requestAudit;
    private final GetStudyQuery getStudy;
    private final GetResultsQuery getResults;
    private final GetCharacteristicsQuery getCharacteristics;
    private final ChangeSpendingLevelUseCase changeSpending;

    OperationsController(GetMarketsQuery getMarkets, ChangeFaresUseCase changeFares,
                         RequestSimulationUseCase requestSimulation, RequestAuditUseCase requestAudit,
                         GetStudyQuery getStudy, GetResultsQuery getResults,
                         GetCharacteristicsQuery getCharacteristics, ChangeSpendingLevelUseCase changeSpending) {
        this.getMarkets = getMarkets;
        this.changeFares = changeFares;
        this.requestSimulation = requestSimulation;
        this.requestAudit = requestAudit;
        this.getStudy = getStudy;
        this.getResults = getResults;
        this.getCharacteristics = getCharacteristics;
        this.changeSpending = changeSpending;
    }

    @GetMapping("/routes")
    List<MarketResponse> routes(@AuthenticationPrincipal Jwt jwt) {
        return getMarkets.listMarkets(player(jwt)).stream().map(MarketResponse::summary).toList();
    }

    @GetMapping("/routes/{routeId}")
    MarketResponse route(@AuthenticationPrincipal Jwt jwt, @PathVariable String routeId) {
        return MarketResponse.detail(getMarkets.getMarket(player(jwt), routeId(routeId)));
    }

    @PutMapping("/routes/{routeId}/fares")
    MarketResponse changeFares(@AuthenticationPrincipal Jwt jwt, @PathVariable String routeId,
                               @Valid @RequestBody FaresRequest request) {
        return MarketResponse.detail(changeFares.changeFares(player(jwt), routeId(routeId), request.toFares()));
    }

    /** {@code 202}: the simulation waits for its fee; its result appears when the wallet has taken it. */
    @PostMapping("/routes/{routeId}/simulations")
    @ResponseStatus(HttpStatus.ACCEPTED)
    StudyAcceptedResponse simulate(@AuthenticationPrincipal Jwt jwt, @PathVariable String routeId,
                                   @Valid @RequestBody FaresRequest request) {
        return StudyAcceptedResponse.from(requestSimulation.requestSimulation(player(jwt), routeId(routeId),
                request.toFares()));
    }

    @PostMapping("/audits")
    @ResponseStatus(HttpStatus.ACCEPTED)
    StudyAcceptedResponse audit(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AuditRequest request) {
        return StudyAcceptedResponse.from(requestAudit.requestAudit(player(jwt), Iata.parse(request.from()),
                Iata.parse(request.to())));
    }

    @GetMapping("/studies/{studyId}")
    StudyResponse study(@AuthenticationPrincipal Jwt jwt, @PathVariable String studyId) {
        return StudyResponse.from(getStudy.getStudy(player(jwt), studyId(studyId)));
    }

    /** Newest first. */
    @GetMapping("/results")
    List<ResultResponse> results(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "7") int days) {
        return getResults.latestResults(player(jwt), days).stream().map(ResultResponse::from).toList();
    }

    /** Round 9 (B5): today's characteristics, bonuses and spending level. */
    @GetMapping("/characteristics")
    CharacteristicsResponse characteristics(@AuthenticationPrincipal Jwt jwt) {
        return CharacteristicsResponse.from(getCharacteristics.characteristics(player(jwt)));
    }

    /** Round 9 (B3): the spending level from the next game day; answers with the characteristics body. */
    @PutMapping("/spending")
    CharacteristicsResponse changeSpending(@AuthenticationPrincipal Jwt jwt,
                                           @Valid @RequestBody SpendingRequest request) {
        PlayerId player = player(jwt);
        changeSpending.changeSpendingLevel(player, request.level());
        return CharacteristicsResponse.from(getCharacteristics.characteristics(player));
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }

    /** A malformed id cannot name a route: same answer as an unknown one. */
    private static RouteId routeId(String raw) {
        try {
            return RouteId.of(raw);
        } catch (InvariantViolationException e) {
            throw new RouteMarketNotFoundException(raw);
        }
    }

    private static StudyId studyId(String raw) {
        try {
            return StudyId.of(raw);
        } catch (InvariantViolationException e) {
            throw new StudyNotFoundException(raw);
        }
    }
}
