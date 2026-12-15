package com.airlinemanager.operations.contract.pact;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.contracttesting.WireEnvelopes;
import com.airlinemanager.operations.domain.event.*;
import com.airlinemanager.operations.domain.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Provider verification of operations-service's messages (round 9 brief P-c): for each interaction a consumer pact
 * names, the real domain event, mapped by the real {@code OutboxDomainEventPublisher} and enveloped as the outbox
 * relay does ({@link WireEnvelopes}).
 */
@Tag("pact-provider")
@Provider("operations-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Asynchronous/Messages", filter = InteractionFilter.ByInteractionType.class)
class OperationsMessagePactProviderTest {

    static final WireEnvelopes WIRE = WireEnvelopes.of("operations-service",
            "com.airlinemanager.operations.adapter.out.messaging.OutboxDomainEventPublisher");
    static final Instant AT = Instant.parse("2026-12-14T10:00:00.123456Z");
    static final String PLAYER_ID = "55555555-6666-7777-8888-999999999999";
    static final String REQUEST_ID = "66666666-7777-8888-9999-aaaaaaaaaaaa";
    static final PlayerId PLAYER = PlayerId.of(PLAYER_ID);
    static final RequestId REQUEST = RequestId.of(REQUEST_ID);

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new MessageTestTarget());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    static UUID id() {
        return UUID.randomUUID();
    }

    // wallet-service: money requests (one interaction per reason)

    @PactVerifyProvider("wallet.CreditRequested v1: flight.revenue in CASH")
    MessageAndMetadata flightRevenue() {
        return WIRE.message(new DayCreditRequested(id(), AT, PLAYER, REQUEST, 125_000));
    }

    @PactVerifyProvider("wallet.DebitRequested v1: flight.loss in CASH")
    MessageAndMetadata flightLoss() {
        return WIRE.message(new DayDebitRequested(id(), AT, PLAYER, REQUEST, 125_000));
    }

    @PactVerifyProvider("wallet.DebitRequested v1: route.study in CASH")
    MessageAndMetadata routeStudy() {
        return WIRE.message(new StudyPaymentRequested(id(), AT, StudyId.newId(), PLAYER, REQUEST, 125_000));
    }

    @PactVerifyProvider("wallet.CreditRequested v1: study.refund in CASH")
    MessageAndMetadata studyRefund() {
        return WIRE.message(new StudyRefundRequested(id(), AT, StudyId.newId(), PLAYER, REQUEST, 125_000));
    }

    // home-view-service: daily results

    static final PlayerId RESULT_PLAYER = PlayerId.of("eeeeeeee-ffff-0000-1111-222222222222");

    @PactVerifyProvider("operations.DailyResultSettled v1")
    MessageAndMetadata dailyResultSettled() {
        return WIRE.message(new DailyResultSettled(id(), AT, RESULT_PLAYER, LocalDate.of(2026, 12, 13), 420_000,
                310_000, 110_000, 1_250, 3));
    }

    @PactVerifyProvider("operations.DailyResultUnpaid v1")
    MessageAndMetadata dailyResultUnpaid() {
        return WIRE.message(new DailyResultUnpaid(id(), AT, RESULT_PLAYER, LocalDate.of(2026, 12, 13), 75_000,
                "wallet.insufficient_funds", -75_000, 0, 75_000, 0, -75_000));
    }

    // round 9 (B1): the additive fields, read by progression-service and home-view-service

    @PactVerifyProvider("operations.DailyResultSettled v1: loan charges")
    MessageAndMetadata dailyResultSettledWithLoanCharges() {
        return WIRE.message(new DailyResultSettled(id(), AT, RESULT_PLAYER, LocalDate.of(2026, 12, 13), 420_000,
                310_000, 110_000, 1_250, 3, 1_815, 108_185));
    }

    @PactVerifyProvider("operations.DailyResultUnpaid v1: day figures")
    MessageAndMetadata dailyResultUnpaidWithDayFigures() {
        return WIRE.message(new DailyResultUnpaid(id(), AT, RESULT_PLAYER, LocalDate.of(2026, 12, 13), 4_200,
                "wallet.insufficient_funds", -3_000, 1_000, 4_000, 1_815, -4_815));
    }

    // --- round 12 part 2 (finance agent): banking-service reads the structural profit (brief M-e) -------------

    @PactVerifyProvider("operations.DailyResultSettled v1: structural profit")
    MessageAndMetadata dailyResultSettledForBanking() {
        return WIRE.message(new DailyResultSettled(id(), AT, RESULT_PLAYER, LocalDate.of(2026, 12, 13), 420_000,
                310_000, 110_000, 1_250, 3, 1_815, 108_185, 0));
    }

    @PactVerifyProvider("operations.DailyResultUnpaid v1: structural profit")
    MessageAndMetadata dailyResultUnpaidForBanking() {
        return WIRE.message(new DailyResultUnpaid(id(), AT, RESULT_PLAYER, LocalDate.of(2026, 12, 13), 4_200,
                "wallet.insufficient_funds", -3_000, 1_000, 4_000, 1_815, -4_815, 0));
    }
}
