package com.airlinemanager.wallet.adapter.out.persistence;

import com.airlinemanager.wallet.application.port.out.WalletRequestLog;
import com.airlinemanager.wallet.domain.event.WalletCredited;
import com.airlinemanager.wallet.domain.event.WalletDebitRejected;
import com.airlinemanager.wallet.domain.event.WalletDebited;
import com.airlinemanager.wallet.domain.event.WalletRequestEvent;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Reason;
import com.airlinemanager.wallet.domain.model.RequestId;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * {@link WalletRequestLog} on the {@code wallet_request} table, through the {@link EntityManager}:
 * an append-only log, not an aggregate, so it has no Spring Data repository of its own.
 */
@Repository
class WalletRequestLogAdapter implements WalletRequestLog {

    static final String CREDITED = "CREDITED";
    static final String DEBITED = "DEBITED";
    static final String DEBIT_REJECTED = "DEBIT_REJECTED";

    private final EntityManager entityManager;

    WalletRequestLogAdapter(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Optional<WalletRequestEvent> find(RequestId requestId) {
        return Optional.ofNullable(entityManager.find(WalletRequestJpaEntity.class, requestId.value()))
                .map(WalletRequestLogAdapter::toDomain);
    }

    @Override
    public void record(WalletRequestEvent answer) {
        String outcome = switch (answer) {
            case WalletCredited ignored -> CREDITED;
            case WalletDebited ignored -> DEBITED;
            case WalletDebitRejected ignored -> DEBIT_REJECTED;
        };
        String rejectionCode = answer instanceof WalletDebitRejected r ? r.rejectionCode() : null;
        Map<String, Long> balances = new LinkedHashMap<>();
        answer.balances().forEach((currency, money) -> balances.put(currency.name(), money.amount()));
        entityManager.persist(new WalletRequestJpaEntity(answer.requestId().value(), answer.eventId(),
                answer.playerId().value(), outcome, answer.amount().currency().name(), answer.amount().amount(),
                answer.reason().value(), balances, rejectionCode, answer.occurredAt()));
    }

    private static WalletRequestEvent toDomain(WalletRequestJpaEntity e) {
        PlayerId playerId = new PlayerId(e.getPlayerId());
        RequestId requestId = new RequestId(e.getRequestId());
        Currency currency = Currency.valueOf(e.getCurrency());
        Money amount = new Money(currency, e.getAmount());
        Reason reason = new Reason(e.getReason());
        Map<Currency, Money> balances = new EnumMap<>(Currency.class);
        e.getBalances().forEach((c, value) -> balances.put(Currency.valueOf(c), new Money(Currency.valueOf(c), value)));
        return switch (e.getOutcome()) {
            case CREDITED -> new WalletCredited(e.getEventId(), e.getOccurredAt(), playerId, requestId, amount, reason, balances);
            case DEBITED -> new WalletDebited(e.getEventId(), e.getOccurredAt(), playerId, requestId, amount, reason, balances);
            case DEBIT_REJECTED -> new WalletDebitRejected(e.getEventId(), e.getOccurredAt(), playerId, requestId, amount,
                    reason, balances, e.getRejectionCode());
            default -> throw new IllegalStateException("Unknown wallet_request outcome " + e.getOutcome());
        };
    }
}
