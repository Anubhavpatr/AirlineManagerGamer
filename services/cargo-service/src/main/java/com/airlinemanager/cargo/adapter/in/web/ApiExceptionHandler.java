package com.airlinemanager.cargo.adapter.in.web;

import com.airlinemanager.cargo.domain.exception.CargoNotUnlockedException;
import com.airlinemanager.cargo.domain.exception.CargoRouteNotFoundException;
import com.airlinemanager.cargo.domain.exception.CargoSettingLockedException;
import com.airlinemanager.cargo.domain.exception.InvalidCargoSettingException;
import com.airlinemanager.cargo.domain.exception.InvalidDaysException;
import com.airlinemanager.cargo.domain.exception.RateChangeCooldownException;
import com.airlinemanager.cargo.domain.exception.RateOutOfRangeException;
import com.airlinemanager.cargo.domain.exception.ServiceChangeCooldownException;
import com.airlinemanager.cargo.domain.exception.UnknownCargoServiceException;
import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.domaincore.InvariantViolationException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.Map;

/** Maps domain errors to RFC 9457 ProblemDetail with the stable error code in {@code code}. */
@RestControllerAdvice
class ApiExceptionHandler {

    static final String BUSY = "system.busy";
    static final String RETRY_AFTER_SECONDS = "1";
    static final String INVALID_REQUEST = "request.invalid";
    static final String CHANGEABLE_AT = "changeableAt";

    private static final Map<Class<? extends DomainException>, HttpStatus> STATUS = Map.of(
            RateOutOfRangeException.class, HttpStatus.BAD_REQUEST,
            InvalidCargoSettingException.class, HttpStatus.BAD_REQUEST,
            InvalidDaysException.class, HttpStatus.BAD_REQUEST,
            InvariantViolationException.class, HttpStatus.BAD_REQUEST,
            CargoRouteNotFoundException.class, HttpStatus.NOT_FOUND,
            UnknownCargoServiceException.class, HttpStatus.NOT_FOUND,
            CargoNotUnlockedException.class, HttpStatus.CONFLICT,
            CargoSettingLockedException.class, HttpStatus.CONFLICT);

    @ExceptionHandler(DomainException.class)
    ProblemDetail handleDomain(DomainException e) {
        return problem(STATUS.getOrDefault(e.getClass(), HttpStatus.UNPROCESSABLE_ENTITY), e.code(), e.getMessage());
    }

    @ExceptionHandler(RateChangeCooldownException.class)
    ProblemDetail handleRateCooldown(RateChangeCooldownException e) {
        return cooldown(e, e.changeableAt());
    }

    @ExceptionHandler(ServiceChangeCooldownException.class)
    ProblemDetail handleServiceCooldown(ServiceChangeCooldownException e) {
        return cooldown(e, e.changeableAt());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail handleUnreadable(HttpMessageNotReadableException e) {
        return problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, "Malformed request body");
    }

    /**
     * The database was busy (lock timeout 55P03, deadlock 40P01, statement timeout 57014): the same request
     * succeeds later, so 503 with {@code Retry-After} (ADR 0019).
     */
    @ExceptionHandler({PessimisticLockingFailureException.class, QueryTimeoutException.class})
    ResponseEntity<ProblemDetail> handleBusy(DataAccessException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS)
                .body(problem(HttpStatus.SERVICE_UNAVAILABLE, BUSY, "The data is busy right now; try again shortly"));
    }

    private static ProblemDetail cooldown(DomainException e, Instant changeableAt) {
        ProblemDetail problem = problem(HttpStatus.CONFLICT, e.code(), e.getMessage());
        problem.setProperty(CHANGEABLE_AT, changeableAt.toString());
        return problem;
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
