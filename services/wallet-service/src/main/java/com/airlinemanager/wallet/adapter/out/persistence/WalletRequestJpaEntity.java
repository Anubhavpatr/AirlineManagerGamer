package com.airlinemanager.wallet.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * One row of {@code wallet_request}: the answer given to one credit or debit request. Written once,
 * never updated. Not part of the {@code Wallet} aggregate's mapping: it is the wallet's idempotency
 * record, like the inbox (ADR 0006).
 */
@Entity
@Table(name = "wallet_request")
class WalletRequestJpaEntity {

    @Id
    @Column(name = "request_id")
    private UUID requestId;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "outcome", nullable = false, length = 30)
    private String outcome;

    @Column(name = "currency", nullable = false, length = 30)
    private String currency;

    @Column(name = "amount", nullable = false)
    private long amount;

    @Column(name = "reason", nullable = false, length = 100)
    private String reason;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "balances", nullable = false, columnDefinition = "jsonb")
    private Map<String, Long> balances;

    @Column(name = "rejection_code", length = 100)
    private String rejectionCode;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    protected WalletRequestJpaEntity() {
    }

    WalletRequestJpaEntity(UUID requestId, UUID eventId, UUID playerId, String outcome, String currency, long amount,
                           String reason, Map<String, Long> balances, String rejectionCode, Instant occurredAt) {
        this.requestId = requestId;
        this.eventId = eventId;
        this.playerId = playerId;
        this.outcome = outcome;
        this.currency = currency;
        this.amount = amount;
        this.reason = reason;
        this.balances = balances;
        this.rejectionCode = rejectionCode;
        this.occurredAt = occurredAt;
    }

    UUID getRequestId() { return requestId; }
    UUID getEventId() { return eventId; }
    UUID getPlayerId() { return playerId; }
    String getOutcome() { return outcome; }
    String getCurrency() { return currency; }
    long getAmount() { return amount; }
    String getReason() { return reason; }
    Map<String, Long> getBalances() { return balances; }
    String getRejectionCode() { return rejectionCode; }
    Instant getOccurredAt() { return occurredAt; }
}
