package com.airlinemanager.staff.contract.pact;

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
import com.airlinemanager.staff.domain.event.HiringPaymentRequested;
import com.airlinemanager.staff.domain.event.PayrollPaymentRequested;
import com.airlinemanager.staff.domain.event.StaffRefundRequested;
import com.airlinemanager.staff.domain.event.TrainingPaymentRequested;
import com.airlinemanager.staff.domain.event.TrainingPointsChanged;
import com.airlinemanager.staff.domain.event.WorkforceChanged;
import com.airlinemanager.staff.domain.model.Characteristic;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.TrainingArea;
import com.airlinemanager.staff.domain.model.TrainingPoints;
import com.airlinemanager.staff.domain.model.TrainingStep;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * Provider verification of staff-service's messages (round 10 brief, B4): for each interaction a consumer pact
 * names, the real domain event, mapped by the real {@code OutboxDomainEventPublisher} and enveloped as the outbox
 * relay does ({@link WireEnvelopes}). Only message interactions ({@code @PactFilter}); HTTP interactions of the
 * same files (web pacts) are verified by their own provider test.
 */
@Tag("pact-provider")
@Provider("staff-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Asynchronous/Messages", filter = InteractionFilter.ByInteractionType.class)
class StaffMessagePactProviderTest {

    static final WireEnvelopes WIRE = WireEnvelopes.of("staff-service",
            "com.airlinemanager.staff.adapter.out.messaging.OutboxDomainEventPublisher");
    static final Instant AT = Instant.parse("2026-12-14T10:00:00.123456Z");
    static final PlayerId PLAYER = PlayerId.of("55555555-6666-7777-8888-999999999999");
    static final UUID REQUEST = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");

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

    @PactVerifyProvider("wallet.DebitRequested v1: staff.hiring in CASH")
    MessageAndMetadata hiring() {
        return WIRE.message(new HiringPaymentRequested(id(), AT, PLAYER, REQUEST, 10, 125_000));
    }

    @PactVerifyProvider("wallet.DebitRequested v1: staff.payroll in CASH")
    MessageAndMetadata payroll() {
        return WIRE.message(new PayrollPaymentRequested(id(), AT, PLAYER, REQUEST, LocalDate.of(2026, 12, 13),
                125_000));
    }

    @PactVerifyProvider("wallet.CreditRequested v1: staff.refund in CASH")
    MessageAndMetadata refund() {
        return WIRE.message(new StaffRefundRequested(id(), AT, PLAYER, REQUEST, UUID.randomUUID(), 125_000));
    }

    // operations-service: the daily payroll

    @PactVerifyProvider("staff.WorkforceChanged v1")
    MessageAndMetadata workforceChanged() {
        return WIRE.message(new WorkforceChanged(id(), AT, PLAYER, 37, 27, 10, 0, 3_840, AT));
    }

    // --- round 12 part 1 (brief T-h): training ---------------------------------------------------------

    @PactVerifyProvider("wallet.DebitRequested v1: staff.training in CASH")
    MessageAndMetadata training() {
        return WIRE.message(new TrainingPaymentRequested(id(), AT, PLAYER, REQUEST, TrainingArea.GROUND,
                TrainingStep.ENTRY, 10, 4_000));
    }

    @PactVerifyProvider("staff.TrainingPointsChanged v1")
    MessageAndMetadata trainingPointsChanged() {
        Map<Characteristic, Integer> points = new EnumMap<>(Characteristic.class);
        for (Characteristic c : Characteristic.values()) {
            points.put(c, 0);
        }
        points.put(Characteristic.VALUE_FOR_MONEY, 10);
        points.put(Characteristic.RELIABILITY, 20);
        points.put(Characteristic.SAFETY, 30);
        return WIRE.message(new TrainingPointsChanged(id(), AT, PLAYER, new TrainingPoints(points), AT));
    }
}
