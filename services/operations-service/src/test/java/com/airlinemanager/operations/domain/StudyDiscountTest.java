package com.airlinemanager.operations.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.operations.domain.event.StudyPaymentRequested;
import com.airlinemanager.operations.domain.event.StudyRefundRequested;
import com.airlinemanager.operations.domain.model.AirportSnapshot;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.airlinemanager.operations.domain.model.MarketStudy;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.StudyDiscount;
import com.airlinemanager.operations.domain.model.StudyDiscounts;
import com.airlinemanager.operations.domain.model.StudyId;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.PRICING;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 8 (brief section C.2, ADR 0028): the discounted fee and the per-player discount totals. */
class StudyDiscountTest {

    static final Instant T1 = Instant.parse("2026-12-14T10:00:00Z");
    static final Instant T2 = T1.plusSeconds(60);
    static final AirportSnapshot ORIGIN = new AirportSnapshot(new Iata("AAA"), 0, 0, 4, new MarketSize(10));
    static final AirportSnapshot DESTINATION = new AirportSnapshot(new Iata("BBB"), 0, 9, 3, new MarketSize(10));

    @Test
    void theFeeIsTheBaseFeeLessTheDiscountRoundedDown() {
        assertThat(StudyDiscount.NONE.apply(30_000)).isEqualTo(30_000);
        assertThat(new StudyDiscount(10).apply(30_000)).isEqualTo(27_000);
        assertThat(new StudyDiscount(40).apply(10_000)).isEqualTo(6_000);
        assertThat(new StudyDiscount(15).apply(5_000)).isEqualTo(4_250);
        assertThat(new StudyDiscount(45).apply(5_000)).isEqualTo(2_750);
        assertThat(new StudyDiscount(60).apply(5_000)).isEqualTo(2_000);
        assertThat(new StudyDiscount(33).apply(10_001)).isEqualTo(6_700); // floor(670,067 / 100)
    }

    @Test
    void aDiscountStaysInItsRange() {
        assertThatThrownBy(() -> new StudyDiscount(-1)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new StudyDiscount(91)).isInstanceOf(InvariantViolationException.class);
        assertThat(StudyDiscount.clamped(-5)).isEqualTo(StudyDiscount.NONE);
        assertThat(StudyDiscount.clamped(150).percent()).isEqualTo(StudyDiscount.MAX_PERCENT);
        assertThat(new StudyDiscount(StudyDiscount.MAX_PERCENT).apply(5_000)).isPositive();
    }

    @Test
    void anAuditIsDebitedAndRefundedAtTheDiscountedFee() {
        MarketStudy audit = MarketStudy.requestAudit(StudyId.newId(), PLAYER, ORIGIN, DESTINATION, PRICING,
                new StudyDiscount(20), RequestId.newId(), T1);
        assertThat(audit.baseCost()).isEqualTo(30_000);
        assertThat(audit.discountPercent()).isEqualTo(20);
        assertThat(audit.cost()).isEqualTo(24_000);
        assertThat(audit.pullDomainEvents()).singleElement().isInstanceOfSatisfying(StudyPaymentRequested.class,
                e -> assertThat(e.amount()).isEqualTo(24_000));

        Duration timeout = Duration.ofMinutes(10);
        assertThat(audit.cancelIfPaymentOverdue(T1.plus(timeout), timeout)).isTrue();
        audit.confirmPayment(audit.debitRequestId(), null, null, null, T2.plus(timeout));
        assertThat(audit.pullDomainEvents()).singleElement().isInstanceOfSatisfying(StudyRefundRequested.class,
                e -> assertThat(e.amount()).isEqualTo(24_000));
    }

    @Test
    void withoutADiscountTheStudyIsAsBefore() {
        MarketStudy audit = MarketStudy.requestAudit(StudyId.newId(), PLAYER, ORIGIN, DESTINATION, PRICING,
                RequestId.newId(), T1);
        assertThat(audit.cost()).isEqualTo(audit.baseCost()).isEqualTo(30_000);
        assertThat(audit.discountPercent()).isZero();
    }

    @Test
    void eachKindKeepsTheLargerTotal() {
        StudyDiscounts d = StudyDiscounts.none(PLAYER).withAudit(20, T1).withSimulation(30, T1);
        assertThat(d.audit().percent()).isEqualTo(20);
        assertThat(d.simulation().percent()).isEqualTo(30);
        assertThat(d.withAudit(10, T2)).as("a smaller total never lowers it").isSameAs(d);
        assertThat(d.withAudit(20, T2)).as("the same total changes nothing").isSameAs(d);
        assertThat(d.withAudit(30, T2).audit().percent()).isEqualTo(30);
    }

    @Test
    void anOlderCompletionIsIgnoredPerKind() {
        StudyDiscounts d = StudyDiscounts.none(PLAYER).withSimulation(45, T2);
        assertThat(d.withSimulation(60, T1)).as("older than the stored simulation total").isSameAs(d);
        assertThat(d.withAudit(10, T1).audit().percent()).as("audit has its own time line").isEqualTo(10);
    }

    @Test
    void theOrderOfDeliveryDoesNotMatter() {
        StudyDiscounts inOrder = StudyDiscounts.none(PLAYER).withAudit(10, T1).withAudit(20, T2);
        StudyDiscounts reversed = StudyDiscounts.none(PLAYER).withAudit(20, T2).withAudit(10, T1);
        assertThat(reversed).isEqualTo(inOrder);
    }
}
