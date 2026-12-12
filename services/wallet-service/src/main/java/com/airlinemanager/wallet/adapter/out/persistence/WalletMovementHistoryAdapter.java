package com.airlinemanager.wallet.adapter.out.persistence;

import com.airlinemanager.wallet.application.port.out.WalletMovementHistory;
import com.airlinemanager.wallet.domain.cashflow.CashFlowPeriod;
import com.airlinemanager.wallet.domain.cashflow.HistoryCursor;
import com.airlinemanager.wallet.domain.cashflow.MovementOutcome;
import com.airlinemanager.wallet.domain.cashflow.ReasonTotal;
import com.airlinemanager.wallet.domain.cashflow.WalletMovement;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.RequestId;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.hibernate.jpa.HibernateHints;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/**
 * {@link WalletMovementHistory} on {@code wallet_request}, in JPQL through the {@link EntityManager}
 * on the existing {@link WalletRequestJpaEntity} (ADR 0025). Both queries are expressible in JPQL,
 * so there is no native SQL.
 *
 * <p>No lock: the rows are written once and never updated (V2), so a read in a read-only
 * transaction sees only complete rows. Entities are loaded read-only, so Hibernate keeps no
 * snapshots of them for dirty checking.
 *
 * <p>The keyset query is served by {@code ix_wallet_request_history (player_id, currency,
 * occurred_at DESC, request_id DESC)} (V4). The redundant {@code occurredAt <= :t} gives the index
 * scan its range bound. The {@code OR} then removes the rows at {@code :t} that are not after the
 * cursor.
 */
@Repository
class WalletMovementHistoryAdapter implements WalletMovementHistory {

    static final String FIRST_PAGE = """
            SELECT r FROM WalletRequestJpaEntity r
            WHERE r.playerId = :playerId AND r.currency = :currency
            ORDER BY r.occurredAt DESC, r.requestId DESC""";

    static final String PAGE_BEFORE = """
            SELECT r FROM WalletRequestJpaEntity r
            WHERE r.playerId = :playerId AND r.currency = :currency
              AND r.occurredAt <= :cursorAt
              AND (r.occurredAt < :cursorAt OR r.requestId < :cursorId)
            ORDER BY r.occurredAt DESC, r.requestId DESC""";

    /**
     * Grouped by reason and outcome, not by category: the category is the domain's
     * {@code CashFlowCategory.of}, applied in Java, so the mapping exists in one place only.
     */
    static final String TOTALS = """
            SELECT r.reason, r.outcome, SUM(r.amount), COUNT(r) FROM WalletRequestJpaEntity r
            WHERE r.playerId = :playerId AND r.currency = :currency
              AND r.outcome IN (:outcomes)
              AND r.occurredAt >= :from AND r.occurredAt < :to
            GROUP BY r.reason, r.outcome""";

    private final EntityManager entityManager;

    WalletMovementHistoryAdapter(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public List<WalletMovement> page(PlayerId playerId, Currency currency, HistoryCursor before, int max) {
        TypedQuery<WalletRequestJpaEntity> query = entityManager
                .createQuery(before == null ? FIRST_PAGE : PAGE_BEFORE, WalletRequestJpaEntity.class)
                .setParameter("playerId", playerId.value())
                .setParameter("currency", currency.name())
                .setHint(HibernateHints.HINT_READ_ONLY, true)
                .setMaxResults(max);
        if (before != null) {
            query.setParameter("cursorAt", before.occurredAt()).setParameter("cursorId", before.requestId());
        }
        return query.getResultList().stream().map(WalletMovementHistoryAdapter::toMovement).toList();
    }

    @Override
    public List<ReasonTotal> totals(PlayerId playerId, Currency currency, CashFlowPeriod period) {
        return entityManager.createQuery(TOTALS, Object[].class)
                .setParameter("playerId", playerId.value())
                .setParameter("currency", currency.name())
                .setParameter("outcomes", List.of(WalletRequestLogAdapter.CREDITED, WalletRequestLogAdapter.DEBITED))
                .setParameter("from", period.from())
                .setParameter("to", period.to())
                .getResultList().stream()
                .map(row -> new ReasonTotal((String) row[0], MovementOutcome.valueOf((String) row[1]),
                        ((Number) row[2]).longValue(), ((Number) row[3]).longValue()))
                .toList();
    }

    static WalletMovement toMovement(WalletRequestJpaEntity e) {
        Currency currency = Currency.valueOf(e.getCurrency());
        return new WalletMovement(new RequestId(e.getRequestId()), e.getOccurredAt(),
                MovementOutcome.valueOf(e.getOutcome()), currency, e.getAmount(), e.getReason(),
                balanceOf(e.getBalances(), currency), e.getRejectionCode());
    }

    /** The JSON map is read through {@link Number}, whatever integer type the JSON mapper produced. */
    private static long balanceOf(Map<String, ? extends Number> balances, Currency currency) {
        Object value = balances.get(currency.name());
        if (!(value instanceof Number number)) {
            throw new IllegalStateException("wallet_request row has no " + currency + " balance");
        }
        return number.longValue();
    }
}
