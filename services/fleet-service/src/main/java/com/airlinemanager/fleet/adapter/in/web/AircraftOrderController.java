package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.fleet.application.port.in.GetAircraftOrderQuery;
import com.airlinemanager.fleet.application.port.in.GetOrderQuoteQuery;
import com.airlinemanager.fleet.application.port.in.PlaceAircraftOrderCommand;
import com.airlinemanager.fleet.application.port.in.PlaceAircraftOrderUseCase;
import com.airlinemanager.fleet.domain.exception.InvalidQuantityException;
import com.airlinemanager.fleet.domain.exception.ModelNotFoundException;
import com.airlinemanager.fleet.domain.exception.OrderNotFoundException;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

/**
 * Multiple-aircraft orders with the purchase discount (round 11 brief F-c, ADR 0039). The player id comes only
 * from the validated JWT ({@code sub}): another player's order is "not found". {@code POST /api/fleet/aircraft}
 * (one aircraft, no discount) is unchanged.
 */
@RestController
@RequestMapping("/api/fleet/orders")
class AircraftOrderController {

    private final GetOrderQuoteQuery quotes;
    private final PlaceAircraftOrderUseCase place;
    private final GetAircraftOrderQuery orders;

    AircraftOrderController(GetOrderQuoteQuery quotes, PlaceAircraftOrderUseCase place, GetAircraftOrderQuery orders) {
        this.quotes = quotes;
        this.place = place;
        this.orders = orders;
    }

    /** {@code 200}; {@code fleet.invalid_quantity} 400, {@code fleet.model_not_found} 404, {@code fleet.model_locked} 409. */
    @GetMapping("/quote")
    OrderQuoteResponse quote(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String modelId,
                             @RequestParam(required = false) String quantity) {
        Integer n = quantity(quantity);
        return OrderQuoteResponse.from(quotes.quote(player(jwt), modelId(modelId), n));
    }

    /** {@code 202}: the order waits for payment; poll {@code GET /api/fleet/orders/{orderId}}. */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    AircraftOrderResponse place(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PlaceOrderRequest request) {
        return AircraftOrderResponse.from(place.place(new PlaceAircraftOrderCommand(player(jwt),
                modelId(request.modelId()), new CabinLayout(request.economy(), request.business(), request.first()),
                request.quantity())));
    }

    @GetMapping("/{orderId}")
    AircraftOrderResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable String orderId) {
        return AircraftOrderResponse.from(orders.getOrder(player(jwt), orderId(orderId)));
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }

    /** Missing stays {@code null} (the domain answers {@code fleet.invalid_quantity}); not an integer: the same. */
    private static Integer quantity(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException e) {
            throw new InvalidQuantityException("The quantity must be a whole number; got " + value);
        }
    }

    /** A missing or malformed model id cannot name a model: same answer as an unknown one. */
    private static AircraftModelId modelId(String id) {
        if (id == null) {
            throw new ModelNotFoundException("An aircraft model is required");
        }
        try {
            return new AircraftModelId(id.trim().toUpperCase(Locale.ROOT));
        } catch (InvariantViolationException e) {
            throw new ModelNotFoundException("Aircraft model " + id + " not found");
        }
    }

    /** A malformed id cannot name an order: same answer as an unknown one. */
    private static AircraftOrderId orderId(String id) {
        try {
            return AircraftOrderId.of(id);
        } catch (InvariantViolationException e) {
            throw new OrderNotFoundException("Order " + id + " not found");
        }
    }
}
