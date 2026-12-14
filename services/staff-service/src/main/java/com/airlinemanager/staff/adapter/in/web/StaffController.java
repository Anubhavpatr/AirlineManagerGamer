package com.airlinemanager.staff.adapter.in.web;

import com.airlinemanager.staff.application.port.in.GetWorkforceQuery;
import com.airlinemanager.staff.application.port.in.HireStaffUseCase;
import com.airlinemanager.staff.application.port.in.RetireStaffUseCase;
import com.airlinemanager.staff.application.port.in.TrainStaffUseCase;
import com.airlinemanager.staff.domain.exception.HiringNotFoundException;
import com.airlinemanager.staff.domain.exception.TrainingNotFoundException;
import com.airlinemanager.staff.domain.model.PlayerId;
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

import java.util.UUID;

/**
 * The Staff HTTP API (frozen contract, round 10 brief Part 2, A). The player id comes only from the validated JWT
 * ({@code sub}); another player's hiring answers 404. Round 12 (brief T-g): training; another player's training
 * answers 404.
 */
@RestController
@RequestMapping("/api/staff")
class StaffController {

    private final GetWorkforceQuery query;
    private final HireStaffUseCase hire;
    private final RetireStaffUseCase retire;
    private final TrainStaffUseCase train;

    StaffController(GetWorkforceQuery query, HireStaffUseCase hire, RetireStaffUseCase retire,
                    TrainStaffUseCase train) {
        this.query = query;
        this.hire = hire;
        this.retire = retire;
        this.train = train;
    }

    @GetMapping
    StaffResponse staff(@AuthenticationPrincipal Jwt jwt) {
        return StaffResponse.from(query.workforce(player(jwt)));
    }

    /** {@code 202}: the hiring waits for the wallet to debit its cost. */
    @PostMapping("/hiring")
    @ResponseStatus(HttpStatus.ACCEPTED)
    HiringResponse hire(@AuthenticationPrincipal Jwt jwt, @RequestBody WorkersRequest request) {
        return HiringResponse.from(hire.hire(player(jwt), request.workers()));
    }

    @GetMapping("/hiring/{requestId}")
    HiringResponse hiring(@AuthenticationPrincipal Jwt jwt, @PathVariable String requestId) {
        return HiringResponse.from(query.hiring(player(jwt), requestId(requestId)));
    }

    @PostMapping("/retirement")
    StaffResponse retire(@AuthenticationPrincipal Jwt jwt, @RequestBody WorkersRequest request) {
        return StaffResponse.from(retire.retire(player(jwt), request.workers()));
    }

    /** {@code 202}: the training waits for the wallet to debit its cost (round 12). */
    @PostMapping("/training")
    @ResponseStatus(HttpStatus.ACCEPTED)
    TrainingResponse train(@AuthenticationPrincipal Jwt jwt, @RequestBody TrainingBody body) {
        return TrainingResponse.from(train.train(player(jwt), body.area(), body.step(), body.workers()));
    }

    @GetMapping("/training/{requestId}")
    TrainingResponse training(@AuthenticationPrincipal Jwt jwt, @PathVariable String requestId) {
        UUID id;
        try {
            id = UUID.fromString(requestId);
        } catch (IllegalArgumentException e) {
            throw new TrainingNotFoundException("No training " + requestId);
        }
        return TrainingResponse.from(query.training(player(jwt), id));
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }

    /** A malformed id cannot name a hiring: same answer as an unknown one. */
    private static UUID requestId(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            throw new HiringNotFoundException("No hiring " + raw);
        }
    }
}
