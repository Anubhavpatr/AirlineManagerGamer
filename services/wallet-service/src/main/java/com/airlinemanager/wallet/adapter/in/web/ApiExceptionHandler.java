package com.airlinemanager.wallet.adapter.in.web;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.wallet.domain.exception.InsufficientFundsException;
import com.airlinemanager.wallet.domain.exception.WalletNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/** Maps domain errors to RFC 9457 ProblemDetail with the stable error code in {@code code}. */
@RestControllerAdvice
class ApiExceptionHandler {

    static final String INVALID_REQUEST = "request.invalid";

    private static final Map<Class<? extends DomainException>, HttpStatus> STATUS = Map.of(
            WalletNotFoundException.class, HttpStatus.NOT_FOUND,
            InsufficientFundsException.class, HttpStatus.CONFLICT,
            InvariantViolationException.class, HttpStatus.BAD_REQUEST);

    @ExceptionHandler(DomainException.class)
    ProblemDetail handleDomain(DomainException e) {
        return problem(STATUS.getOrDefault(e.getClass(), HttpStatus.UNPROCESSABLE_ENTITY), e.code(), e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail handleInvalidBody(MethodArgumentNotValidException e) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + " " + f.getDefaultMessage())
                .sorted()
                .reduce((a, b) -> a + "; " + b)
                .orElse("Invalid request");
        return problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, detail);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail handleUnreadable(HttpMessageNotReadableException e) {
        return problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, "Malformed request body");
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
