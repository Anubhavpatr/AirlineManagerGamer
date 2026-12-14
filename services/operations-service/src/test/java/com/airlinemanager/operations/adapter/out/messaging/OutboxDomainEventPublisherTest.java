package com.airlinemanager.operations.adapter.out.messaging;

import com.airlinemanager.operations.domain.event.DailyResultSettled;
import com.airlinemanager.operations.domain.event.DailyResultUnpaid;
import com.airlinemanager.operations.domain.event.DayCreditRequested;
import com.airlinemanager.operations.domain.event.DayDebitRequested;
import com.airlinemanager.operations.domain.event.FaresChanged;
import com.airlinemanager.operations.domain.event.StudyPaymentRequested;
import com.airlinemanager.operations.domain.event.StudyRefundRequested;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.StudyId;
import com.airlinemanager.outbox.OutboxMessage;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxDomainEventPublisherTest {

    static final PlayerId PLAYER = PlayerId.of("11111111-1111-4111-8111-111111111111");
    static final RouteId ROUTE = RouteId.of("33333333-3333-4333-8333-333333333333");
    static final RequestId REQUEST = RequestId.of("99999999-9999-4999-8999-999999999999");
    static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    static final LocalDate DAY = LocalDate.parse("2026-12-14");

    @Test
    void faresChangedGoesToTheMarketTopic() {
        UUID id = UUID.randomUUID();
        OutboxMessage m = OutboxDomainEventPublisher.toOutboxMessage(
                new FaresChanged(id, NOW, ROUTE, PLAYER, new Fares(100, 300, 500), DAY.plusDays(1)));

        assertThat(m.id()).isEqualTo(id);
        assertThat(m.topic()).isEqualTo("operations.market.events.v1");
        assertThat(m.eventType()).isEqualTo("operations.FaresChanged");
        assertThat(m.eventVersion()).isEqualTo(1);
        assertThat(m.aggregateId()).isEqualTo(PLAYER.toString());
        assertThat(m.payload()).isEqualTo(new FaresChangedPayloadV1(ROUTE.toString(), PLAYER.toString(), 100, 300, 500,
                "2026-12-15"));
    }

    @Test
    void dailyResultsGoToTheResultTopic() {
        OutboxMessage settled = OutboxDomainEventPublisher.toOutboxMessage(
                new DailyResultSettled(UUID.randomUUID(), NOW, PLAYER, DAY, 1000, 400, 600, 200, 1));
        assertThat(settled.topic()).isEqualTo("operations.result.events.v1");
        assertThat(settled.eventType()).isEqualTo("operations.DailyResultSettled");
        assertThat(settled.payload()).isEqualTo(new DailyResultSettledPayloadV1(PLAYER.toString(), "2026-12-14", 1000,
                400, 600, 200, 1, 0, 600, 0));

        OutboxMessage withLoans = OutboxDomainEventPublisher.toOutboxMessage(
                new DailyResultSettled(UUID.randomUUID(), NOW, PLAYER, DAY, 1000, 400, 600, 200, 1, 150, 450));
        assertThat(withLoans.payload()).isEqualTo(new DailyResultSettledPayloadV1(PLAYER.toString(), "2026-12-14",
                1000, 400, 600, 200, 1, 150, 450, 0));

        OutboxMessage withPayroll = OutboxDomainEventPublisher.toOutboxMessage(
                new DailyResultSettled(UUID.randomUUID(), NOW, PLAYER, DAY, 1000, 400, 600, 200, 1, 150, 250, 200));
        assertThat(withPayroll.payload()).isEqualTo(new DailyResultSettledPayloadV1(PLAYER.toString(), "2026-12-14",
                1000, 400, 600, 200, 1, 150, 250, 200));

        OutboxMessage unpaid = OutboxDomainEventPublisher.toOutboxMessage(new DailyResultUnpaid(UUID.randomUUID(), NOW,
                PLAYER, DAY, 300, "wallet.insufficient_funds", -300, 100, 400, 50, -350));
        assertThat(unpaid.eventType()).isEqualTo("operations.DailyResultUnpaid");
        assertThat(unpaid.payload()).isEqualTo(new DailyResultUnpaidPayloadV1(PLAYER.toString(), "2026-12-14", 300,
                "wallet.insufficient_funds", -300, 100, 400, 50, -350, 0));

        OutboxMessage unpaidWithPayroll = OutboxDomainEventPublisher.toOutboxMessage(new DailyResultUnpaid(
                UUID.randomUUID(), NOW, PLAYER, DAY, 300, "wallet.insufficient_funds", -300, 100, 400, 50, -450, 100));
        assertThat(unpaidWithPayroll.payload()).isEqualTo(new DailyResultUnpaidPayloadV1(PLAYER.toString(),
                "2026-12-14", 300, "wallet.insufficient_funds", -300, 100, 400, 50, -450, 100));
    }

    @Test
    void moneyRequestsAreWalletCommandsInTheWalletsLanguage() {
        assertThat(OutboxDomainEventPublisher.toOutboxMessage(new DayCreditRequested(UUID.randomUUID(), NOW, PLAYER,
                REQUEST, 600))).satisfies(m -> {
            assertThat(m.topic()).isEqualTo("wallet.wallet.commands.v1");
            assertThat(m.eventType()).isEqualTo("wallet.CreditRequested");
            assertThat(m.aggregateType()).isEqualTo("Wallet");
            assertThat(m.aggregateId()).isEqualTo(PLAYER.toString());
            assertThat(m.payload()).isEqualTo(new MoneyRequestPayloadV1(REQUEST.toString(), PLAYER.toString(), "CASH",
                    600, "flight.revenue"));
        });
        assertThat(OutboxDomainEventPublisher.toOutboxMessage(new DayDebitRequested(UUID.randomUUID(), NOW, PLAYER,
                REQUEST, 350)).payload()).isEqualTo(new MoneyRequestPayloadV1(REQUEST.toString(), PLAYER.toString(),
                "CASH", 350, "flight.loss"));
        StudyId study = StudyId.newId();
        OutboxMessage fee = OutboxDomainEventPublisher.toOutboxMessage(new StudyPaymentRequested(UUID.randomUUID(), NOW,
                study, PLAYER, REQUEST, 5000));
        assertThat(fee.eventType()).isEqualTo("wallet.DebitRequested");
        assertThat(((MoneyRequestPayloadV1) fee.payload()).reason()).isEqualTo("route.study");
        OutboxMessage refund = OutboxDomainEventPublisher.toOutboxMessage(new StudyRefundRequested(UUID.randomUUID(),
                NOW, study, PLAYER, REQUEST, 5000));
        assertThat(refund.eventType()).isEqualTo("wallet.CreditRequested");
        assertThat(((MoneyRequestPayloadV1) refund.payload()).reason()).isEqualTo("study.refund");
    }
}
