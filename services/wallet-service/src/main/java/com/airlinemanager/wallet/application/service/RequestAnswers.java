package com.airlinemanager.wallet.application.service;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.wallet.application.port.out.WalletRequestLog;
import com.airlinemanager.wallet.domain.event.WalletRequestEvent;

import java.util.List;

/** Shared step of the credit and debit use cases. */
final class RequestAnswers {

    private RequestAnswers() {
    }

    /** Keeps every answer the wallet recorded, so a repeated request id gets the same one. */
    static void record(WalletRequestLog requestLog, List<DomainEvent> events) {
        events.stream()
                .filter(WalletRequestEvent.class::isInstance)
                .map(WalletRequestEvent.class::cast)
                .forEach(requestLog::record);
    }
}
