package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.CharacteristicAllocatedFact;
import com.airlinemanager.operations.application.port.in.LoanEventFact;
import com.airlinemanager.operations.application.port.in.ReplicateAllocationsUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateLoanChargesUseCase;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.LoanCharge;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 9: {@code banking.loan.events.v1} and {@code progression.standing.events.v1} as operations reads them. */
class LoanAndProgressionListenersTest {

    final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    final EnvelopeReader reader = new EnvelopeReader(mapper);
    final List<Object> calls = new ArrayList<>();
    final UUID eventId = UUID.randomUUID();
    final String player = UUID.randomUUID().toString();
    final String loan = UUID.randomUUID().toString();
    static final Instant OCCURRED = Instant.parse("2026-12-11T04:14:51Z");

    final LoanEventsListener loans = new LoanEventsListener(f -> {
        calls.add(f);
        return ReplicateLoanChargesUseCase.Outcome.INSERTED;
    }, reader);
    final ProgressionEventsListener progression = new ProgressionEventsListener(f -> {
        calls.add(f);
        return ReplicateAllocationsUseCase.Outcome.APPLIED;
    }, reader);

    String envelope(String type, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"aggregateType":"X","aggregateId":"%s",
                 "occurredAt":"2026-12-11T04:14:51Z","producer":"test","payload":%s}
                """.formatted(eventId, type, player, payload);
    }

    static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>("topic", 0, 0L, "key", value);
    }

    @Test
    void loanDisbursedAndTermsChangedCarryTheWeeklyPayment() throws Exception {
        loans.onLoanEvent(record(envelope("banking.LoanDisbursed", """
                {"loanId":"%s","playerId":"%s","bankId":"MINIBANK","principal":100000,"weeklyPayment":12708,
                 "termWeeks":8}""".formatted(loan, player))));
        loans.onLoanEvent(record(envelope("banking.LoanTermsChanged", """
                {"loanId":"%s","playerId":"%s","weeklyPayment":7500,"weeksLeft":8,"remaining":60000,
                 "reason":"REPAYMENT","changedAt":"2026-12-11T05:00:00Z"}""".formatted(loan, player))));
        loans.onLoanEvent(record(envelope("banking.LoanTermsChanged", """
                {"loanId":"%s","playerId":"%s","weeklyPayment":7000,"changedAt":null}""".formatted(loan, player))));
        assertThat(calls).containsExactly(
                new LoanEventFact(eventId, LoanCharge.LoanEvent.DISBURSED, UUID.fromString(loan), PlayerId.of(player),
                        12_708L, OCCURRED),
                new LoanEventFact(eventId, LoanCharge.LoanEvent.TERMS_CHANGED, UUID.fromString(loan),
                        PlayerId.of(player), 7_500L, Instant.parse("2026-12-11T05:00:00Z")),
                new LoanEventFact(eventId, LoanCharge.LoanEvent.TERMS_CHANGED, UUID.fromString(loan),
                        PlayerId.of(player), 7_000L, OCCURRED));
    }

    @Test
    void repaidAndDefaultedNeedNoPaymentAndInstallmentEventsAreIgnored() throws Exception {
        loans.onLoanEvent(record(envelope("banking.LoanRepaid", """
                {"loanId":"%s","playerId":"%s"}""".formatted(loan, player))));
        loans.onLoanEvent(record(envelope("banking.LoanDefaulted", """
                {"loanId":"%s","playerId":"%s","remaining":5000}""".formatted(loan, player))));
        loans.onLoanEvent(record(envelope("banking.LoanInstallmentPaid", """
                {"loanId":"%s","playerId":"%s","installment":1,"amount":12708,"remaining":1}""".formatted(loan, player))));
        assertThat(calls).extracting(c -> ((LoanEventFact) c).event())
                .containsExactly(LoanCharge.LoanEvent.REPAID, LoanCharge.LoanEvent.DEFAULTED);
        assertThat(calls).allSatisfy(c -> assertThat(((LoanEventFact) c).weeklyPayment()).isNull());
    }

    @Test
    void aDisbursementWithoutWeeklyPaymentIsUnprocessable() {
        assertThatThrownBy(() -> loans.onLoanEvent(record(envelope("banking.LoanDisbursed", """
                {"loanId":"%s","playerId":"%s"}""".formatted(loan, player)))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> loans.onLoanEvent(record(envelope("banking.LoanRepaid", """
                {"loanId":"not-a-uuid","playerId":"%s"}""".formatted(player)))))
                .isInstanceOf(UnprocessableEventException.class);
    }

    @Test
    void allocationsAreReadAndOtherProgressionEventsIgnored() throws Exception {
        progression.onProgressionEvent(record(envelope("progression.CharacteristicPointsAllocated", """
                {"playerId":"%s","characteristic":"COMFORT","points":20,"total":40,"unallocated":10,
                 "allocatedAt":"2026-12-11T05:00:00Z"}""".formatted(player))));
        progression.onProgressionEvent(record(envelope("progression.CharacteristicPointsAllocated", """
                {"playerId":"%s","characteristic":"EXTRAS","total":10}""".formatted(player))));
        progression.onProgressionEvent(record(envelope("progression.CharacteristicPointsAllocated", """
                {"playerId":"%s","characteristic":"SAFETY","total":10}""".formatted(player))));
        progression.onProgressionEvent(record(envelope("progression.StarsChanged", """
                {"playerId":"%s","stars":1}""".formatted(player))));
        assertThat(calls).containsExactly(
                new CharacteristicAllocatedFact(eventId, PlayerId.of(player), Characteristic.COMFORT, 40,
                        Instant.parse("2026-12-11T05:00:00Z")),
                new CharacteristicAllocatedFact(eventId, PlayerId.of(player), Characteristic.EXTRAS, 10, OCCURRED));
    }
}
