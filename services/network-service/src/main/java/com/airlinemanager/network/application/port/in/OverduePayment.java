package com.airlinemanager.network.application.port.in;

import java.util.Objects;
import java.util.UUID;

/** Something still waiting for the wallet after the payment timeout: a route, a hub or an audit, by id. */
public record OverduePayment(Kind kind, UUID id) {

    public enum Kind {
        ROUTE,
        HUB,
        AUDIT
    }

    public OverduePayment {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(id, "id");
    }

    @Override
    public String toString() {
        return kind.name().toLowerCase(java.util.Locale.ROOT) + " " + id;
    }
}
