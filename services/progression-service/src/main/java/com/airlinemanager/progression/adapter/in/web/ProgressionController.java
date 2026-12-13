package com.airlinemanager.progression.adapter.in.web;

import com.airlinemanager.progression.adapter.in.web.ProgressionResponses.CharacteristicPointsResponse;
import com.airlinemanager.progression.adapter.in.web.ProgressionResponses.RankingResponse;
import com.airlinemanager.progression.adapter.in.web.ProgressionResponses.StandingResponse;
import com.airlinemanager.progression.application.port.in.AllocateCharacteristicPointsUseCase;
import com.airlinemanager.progression.application.port.in.GetCharacteristicPointsQuery;
import com.airlinemanager.progression.application.port.in.GetRankingQuery;
import com.airlinemanager.progression.application.port.in.GetStandingQuery;
import com.airlinemanager.progression.domain.model.PlayerId;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The Progression HTTP API (frozen contract, round 9 brief, A). The player comes only from the JWT ({@code sub}). */
@RestController
@RequestMapping("/api/progression")
class ProgressionController {

    private final GetStandingQuery standing;
    private final GetRankingQuery ranking;
    private final GetCharacteristicPointsQuery points;
    private final AllocateCharacteristicPointsUseCase allocate;

    ProgressionController(GetStandingQuery standing, GetRankingQuery ranking, GetCharacteristicPointsQuery points,
                          AllocateCharacteristicPointsUseCase allocate) {
        this.standing = standing;
        this.ranking = ranking;
        this.points = points;
        this.allocate = allocate;
    }

    @GetMapping("/standing")
    StandingResponse standing(@AuthenticationPrincipal Jwt jwt) {
        return StandingResponse.from(standing.standing(player(jwt)));
    }

    @GetMapping("/ranking")
    RankingResponse ranking(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String tier,
                            @RequestParam(required = false) Integer page) {
        return RankingResponse.from(ranking.ranking(player(jwt), tier, page));
    }

    @GetMapping("/characteristic-points")
    CharacteristicPointsResponse characteristicPoints(@AuthenticationPrincipal Jwt jwt) {
        return CharacteristicPointsResponse.from(points.characteristicPoints(player(jwt)));
    }

    /** {@code 200} with the {@code GET} body, read after the allocation committed. */
    @PostMapping("/characteristic-points")
    CharacteristicPointsResponse allocate(@AuthenticationPrincipal Jwt jwt,
                                          @Valid @RequestBody AllocateRequest request) {
        PlayerId player = player(jwt);
        allocate.allocate(player, request.characteristic(), request.points());
        return CharacteristicPointsResponse.from(points.characteristicPoints(player));
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }
}
