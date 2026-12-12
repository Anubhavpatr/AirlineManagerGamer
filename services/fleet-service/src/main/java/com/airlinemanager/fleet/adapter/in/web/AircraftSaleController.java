package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.fleet.application.port.in.GetSaleQuoteQuery;
import com.airlinemanager.fleet.application.port.in.SellAircraftCommand;
import com.airlinemanager.fleet.application.port.in.SellAircraftUseCase;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;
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
 * Selling an aircraft to the market (ADR 0020): a quote, then a sale guarded by the accepted value
 * ({@code fleet.sale_value_changed} 409 when the aircraft is now worth less). The player id comes only
 * from the validated JWT ({@code sub}); another player's aircraft is "not found".
 */
@RestController
@RequestMapping("/api/fleet/aircraft/{id}")
class AircraftSaleController {

    private final GetSaleQuoteQuery quotes;
    private final SellAircraftUseCase sell;

    AircraftSaleController(GetSaleQuoteQuery quotes, SellAircraftUseCase sell) {
        this.quotes = quotes;
        this.sell = sell;
    }

    @GetMapping("/sale-quote")
    SaleQuoteResponse quote(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        return SaleQuoteResponse.from(quotes.quote(player(jwt), aircraftId(id)));
    }

    /** {@code 202}: sold; the credit reaches the wallet through the outbox. */
    @PostMapping("/sale")
    @ResponseStatus(HttpStatus.ACCEPTED)
    SaleResponse sell(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
                      @Valid @RequestBody SaleRequest request) {
        return SaleResponse.from(sell.sell(new SellAircraftCommand(player(jwt), aircraftId(id), request.minValue())));
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }

    /** A malformed id cannot name an aircraft: same answer as an unknown one. */
    private static AircraftId aircraftId(String id) {
        try {
            return AircraftId.of(id);
        } catch (InvariantViolationException e) {
            throw new AircraftNotFoundException("Aircraft " + id + " not found");
        }
    }
}
