package com.airlinemanager.banking.adapter.in.web;

import com.airlinemanager.banking.application.port.in.GetRatingQuery;
import com.airlinemanager.banking.application.port.in.QuoteMarketLoanQuery;
import com.airlinemanager.banking.application.port.in.TakeMarketLoanCommand;
import com.airlinemanager.banking.application.port.in.TakeMarketLoanUseCase;
import com.airlinemanager.banking.domain.exception.BankNotFoundException;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.PlayerId;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Round 12 part 2 (brief M-d, ADR 0042): the credit rating and financial-markets loans. The player id comes only
 * from the validated JWT ({@code sub}). A market loan is listed and served by {@code GET /api/banking/loans} like
 * any loan (with {@code kind} and {@code forecast}).
 */
@RestController
@RequestMapping("/api/banking")
class MarketLoansController {

    private final GetRatingQuery getRating;
    private final QuoteMarketLoanQuery quote;
    private final TakeMarketLoanUseCase take;

    MarketLoansController(GetRatingQuery getRating, QuoteMarketLoanQuery quote, TakeMarketLoanUseCase take) {
        this.getRating = getRating;
        this.quote = quote;
        this.take = take;
    }

    @GetMapping("/rating")
    RatingResponse rating(@AuthenticationPrincipal Jwt jwt) {
        return RatingResponse.from(getRating.rating(player(jwt)));
    }

    /** No side effects. */
    @GetMapping("/market-quote")
    MarketQuoteResponse quote(@AuthenticationPrincipal Jwt jwt, @RequestParam String bankId,
                              @RequestParam long principal, @RequestParam int termWeeks) {
        return MarketQuoteResponse.from(quote.quote(player(jwt), bankId(bankId), principal, termWeeks));
    }

    /** {@code 202}: the loan waits for the wallet to credit the principal, as an express loan. */
    @PostMapping("/market-loans")
    @ResponseStatus(HttpStatus.ACCEPTED)
    LoanAcceptedResponse take(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody MarketLoanRequest request) {
        return LoanAcceptedResponse.from(take.take(new TakeMarketLoanCommand(player(jwt), bankId(request.bankId()),
                request.principal(), request.termWeeks(), request.forecastValue())));
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }

    private static BankId bankId(String raw) {
        return BankId.tryParse(raw).orElseThrow(() -> new BankNotFoundException("No bank " + raw));
    }
}
