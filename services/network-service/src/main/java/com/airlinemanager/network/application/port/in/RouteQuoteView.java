package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.RouteQuote;

/** The route quote from hub {@code from} to {@code to} (ADR 0015). */
public record RouteQuoteView(Iata from, Iata to, RouteQuote quote) {
}
