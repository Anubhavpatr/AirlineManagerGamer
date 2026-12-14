package com.airlinemanager.staff.adapter.out.messaging;

import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.staff.adapter.out.messaging.StaffPayloads.MoneyRequestPayloadV1;
import com.airlinemanager.staff.adapter.out.messaging.StaffPayloads.WorkforceChangedPayloadV1;
import com.airlinemanager.staff.domain.event.HiringPaymentRequested;
import com.airlinemanager.staff.domain.event.PayrollPaymentRequested;
import com.airlinemanager.staff.domain.event.StaffRefundRequested;
import com.airlinemanager.staff.domain.event.WorkforceChanged;
import com.airlinemanager.staff.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxDomainEventPublisherTest {

    static final PlayerId PLAYER = PlayerId.of("66666666-6666-6666-6666-666666666666");
    static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    static final UUID REQUEST = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @Test
    void workforceChangedGoesToTheStaffTopicKeyedByPlayer() {
        OutboxMessage m = OutboxDomainEventPublisher.toOutboxMessage(new WorkforceChanged(UUID.randomUUID(), NOW,
                PLAYER, 37, 27, 10, 0, 3_840, NOW));
        assertThat(m.topic()).isEqualTo("staff.workforce.events.v1");
        assertThat(m.eventType()).isEqualTo("staff.WorkforceChanged");
        assertThat(m.eventVersion()).isEqualTo(1);
        assertThat(m.aggregateType()).isEqualTo("Workforce");
        assertThat(m.aggregateId()).isEqualTo(PLAYER.toString());
        assertThat(m.payload()).isEqualTo(new WorkforceChangedPayloadV1(PLAYER.toString(), 37, 27, 10, 0, 3_840,
                "2026-12-14T10:00:00Z"));
    }

    @Test
    void moneyRequestsAreWalletCommandsInCash() {
        OutboxMessage hiring = OutboxDomainEventPublisher.toOutboxMessage(new HiringPaymentRequested(
                UUID.randomUUID(), NOW, PLAYER, REQUEST, 10, 3_000));
        assertThat(hiring.topic()).isEqualTo("wallet.wallet.commands.v1");
        assertThat(hiring.eventType()).isEqualTo("wallet.DebitRequested");
        assertThat(hiring.aggregateType()).isEqualTo("Wallet");
        assertThat(hiring.aggregateId()).isEqualTo(PLAYER.toString());
        assertThat(hiring.payload()).isEqualTo(new MoneyRequestPayloadV1(REQUEST.toString(), PLAYER.toString(), "CASH",
                3_000, "staff.hiring"));

        OutboxMessage payroll = OutboxDomainEventPublisher.toOutboxMessage(new PayrollPaymentRequested(
                UUID.randomUUID(), NOW, PLAYER, REQUEST, LocalDate.parse("2031-01-06"), 3_840));
        assertThat(payroll.eventType()).isEqualTo("wallet.DebitRequested");
        assertThat(payroll.payload()).isEqualTo(new MoneyRequestPayloadV1(REQUEST.toString(), PLAYER.toString(),
                "CASH", 3_840, "staff.payroll"));

        UUID refund = UUID.randomUUID();
        OutboxMessage credit = OutboxDomainEventPublisher.toOutboxMessage(new StaffRefundRequested(UUID.randomUUID(),
                NOW, PLAYER, refund, REQUEST, 1_200));
        assertThat(credit.eventType()).isEqualTo("wallet.CreditRequested");
        assertThat(credit.payload()).isEqualTo(new MoneyRequestPayloadV1(refund.toString(), PLAYER.toString(), "CASH",
                1_200, "staff.refund"));
    }
}
