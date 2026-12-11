package com.airlinemanager.world.adapter.in.web;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.world.domain.exception.AirportNotFoundException;
import com.airlinemanager.world.domain.exception.ContinentNotFoundException;
import com.airlinemanager.world.domain.exception.CountryNotFoundException;
import com.airlinemanager.world.domain.exception.GameWorldNotStartedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/** Maps domain errors to RFC 9457 ProblemDetail with the stable error code in {@code code}. */
@RestControllerAdvice
class ApiExceptionHandler {

    private static final Map<Class<? extends DomainException>, HttpStatus> STATUS = Map.of(
            AirportNotFoundException.class, HttpStatus.NOT_FOUND,
            ContinentNotFoundException.class, HttpStatus.NOT_FOUND,
            CountryNotFoundException.class, HttpStatus.NOT_FOUND,
            GameWorldNotStartedException.class, HttpStatus.SERVICE_UNAVAILABLE,
            InvariantViolationException.class, HttpStatus.BAD_REQUEST);

    @ExceptionHandler(DomainException.class)
    ProblemDetail handleDomain(DomainException e) {
        return problem(STATUS.getOrDefault(e.getClass(), HttpStatus.UNPROCESSABLE_ENTITY), e.code(), e.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
