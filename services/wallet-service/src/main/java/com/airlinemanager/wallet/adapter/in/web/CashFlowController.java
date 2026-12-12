package com.airlinemanager.wallet.adapter.in.web;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.wallet.application.port.in.CashFlowHistoryRequest;
import com.airlinemanager.wallet.application.port.in.CashFlowSummaryRequest;
import com.airlinemanager.wallet.application.port.in.GetCashFlowHistoryQuery;
import com.airlinemanager.wallet.application.port.in.GetCashFlowSummaryQuery;
import com.airlinemanager.wallet.domain.cashflow.CashFlowPeriod;
import com.airlinemanager.wallet.domain.cashflow.HistoryCursor;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.PlayerId;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.format.DateTimeParseException;

/**
 * The cash-flow screen (ADR 0025). Read-only. The player comes only from the validated JWT
 * ({@code sub}). There is no player parameter, so another player's money cannot be addressed.
 *
 * <p>Parameters are taken as strings and parsed here, so a malformed value gets this context's
 * stable code ({@code wallet.invalid_*}, 400 through {@link ApiExceptionHandler}). Spring's generic
 * type-mismatch error would not carry that code.
 */
@RestController
@RequestMapping("/api/wallets/me")
class CashFlowController {

    static final String INVALID_CURRENCY = "wallet.invalid_currency";

    private final GetCashFlowHistoryQuery history;
    private final GetCashFlowSummaryQuery summary;

    CashFlowController(GetCashFlowHistoryQuery history, GetCashFlowSummaryQuery summary) {
        this.history = history;
        this.summary = summary;
    }

    /** {@code GET /api/wallets/me/transactions?currency=CASH&limit=50&before=<cursor>}, newest first. */
    @GetMapping("/transactions")
    CashFlowHistoryResponse transactions(@AuthenticationPrincipal Jwt jwt,
                                         @RequestParam(required = false) String currency,
                                         @RequestParam(required = false) String limit,
                                         @RequestParam(required = false) String before) {
        CashFlowHistoryRequest request = new CashFlowHistoryRequest(PlayerId.of(jwt.getSubject()),
                currency(currency), limit(limit), before == null ? null : HistoryCursor.decode(before));
        return CashFlowHistoryResponse.from(history.history(request));
    }

    /** {@code GET /api/wallets/me/summary?from=<instant>&to=<instant>&currency=CASH}, range {@code [from, to)}. */
    @GetMapping("/summary")
    CashFlowSummaryResponse summary(@AuthenticationPrincipal Jwt jwt,
                                    @RequestParam(required = false) String from,
                                    @RequestParam(required = false) String to,
                                    @RequestParam(required = false) String currency) {
        CashFlowSummaryRequest request = new CashFlowSummaryRequest(PlayerId.of(jwt.getSubject()),
                currency(currency), instant(from, "from"), instant(to, "to"));
        return CashFlowSummaryResponse.from(summary.summary(request));
    }

    static Currency currency(String value) {
        if (value == null) {
            return Currency.CASH;
        }
        try {
            return Currency.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new InvariantViolationException(INVALID_CURRENCY,
                    "currency must be one of CASH, CREDITS, PRESTIGE, RESEARCH_POINTS");
        }
    }

    static int limit(String value) {
        if (value == null) {
            return CashFlowHistoryRequest.DEFAULT_LIMIT;
        }
        try {
            return Integer.parseInt(value.strip());
        } catch (NumberFormatException e) {
            throw new InvariantViolationException(CashFlowHistoryRequest.INVALID_LIMIT,
                    "limit must be a whole number between 1 and " + CashFlowHistoryRequest.MAX_LIMIT);
        }
    }

    static Instant instant(String value, String name) {
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(value.strip());
        } catch (DateTimeParseException e) {
            throw new InvariantViolationException(CashFlowPeriod.INVALID,
                    name + " must be an ISO-8601 instant such as 2026-12-13T00:00:00Z");
        }
    }
}
