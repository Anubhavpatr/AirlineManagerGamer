package com.airlinemanager.banking;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

/** The loan sagas, the installment job and the unlock replica against real Postgres and Kafka with the fake wallet. */
class LoansIntegrationTest extends BankingIntegrationTestSupport {

    static final Duration GAME_WEEK = Duration.ofDays(7); // speed 1

    private String activeLoan(String player, long principal, int weeks) throws InterruptedException {
        ResponseEntity<JsonNode> taken = post(player, "/api/banking/loans",
                Map.of("bankId", "MINIBANK", "principal", principal, "termWeeks", weeks));
        assertThat(taken.getStatusCode().value()).isEqualTo(202);
        String loanId = taken.getBody().get("loanId").asText();
        awaitBody(player, "/api/banking/loans/" + loanId, "the loan to be disbursed",
                l -> "ACTIVE".equals(l.get("status").asText()));
        return loanId;
    }

    @Test
    void migrationSeedsTheFiveBanks() {
        assertThat(count("SELECT count(*) FROM banking.bank")).isEqualTo(5);
        assertThat(count("SELECT count(*) FROM banking.bank WHERE unlock_research_id IS NULL")).isEqualTo(1);
        assertThat(count("SELECT max_outstanding FROM banking.bank WHERE bank_id = 'ATLAS'")).isEqualTo(250_000_000);
    }

    @Test
    void disbursementCreditsThePrincipalAndPublishesLoanDisbursed() throws Exception {
        String player = UUID.randomUUID().toString();
        String loanId = activeLoan(player, 100_000, 8);
        List<JsonNode> commands = WALLET.awaitCommands(player, 1);
        assertThat(commands.get(0).get("eventType").asText()).isEqualTo("wallet.CreditRequested");
        assertThat(commands.get(0).get("payload").get("reason").asText()).isEqualTo("loan.disbursement");
        assertThat(commands.get(0).get("payload").get("amount").asLong()).isEqualTo(100_000);
        JsonNode disbursed = events(LOAN_EVENTS, player, 1).get(0);
        assertThat(disbursed.get("eventType").asText()).isEqualTo("banking.LoanDisbursed");
        assertThat(disbursed.get("payload").get("loanId").asText()).isEqualTo(loanId);
        assertThat(disbursed.get("payload").get("termWeeks").asInt()).isEqualTo(8);
    }

    @Test
    void installmentIsChargedAfterOneGameWeekAndAMissAddsAPenalty() throws Exception {
        String player = UUID.randomUUID().toString();
        String loanId = activeLoan(player, 100_000, 8);
        assertThat(chargeEverything()).isZero();
        clock.advance(GAME_WEEK);
        WALLET.setCash(player, 0);
        assertThat(chargeEverything()).isGreaterThanOrEqualTo(1);
        JsonNode missed = awaitBody(player, "/api/banking/loans/" + loanId, "the missed installment",
                l -> l.get("consecutiveMisses").asInt() == 1);
        long weekly = missed.get("weeklyPayment").asLong();
        assertThat(missed.get("remaining").asLong()).isEqualTo(missed.get("total").asLong() + weekly * 5 / 100);
        clock.advance(Duration.ofDays(1));
        WALLET.setCash(player, 1_000_000);
        chargeEverything();
        JsonNode paid = awaitBody(player, "/api/banking/loans/" + loanId, "the paid retry",
                l -> l.get("weeksLeft").asInt() == 7);
        assertThat(paid.get("consecutiveMisses").asInt()).isZero();
        assertThat(WALLET.commands(player)).filteredOn(c -> c.get("payload").get("reason").asText()
                .equals("loan.installment")).hasSize(2);
    }

    @Test
    void concurrentJobInstancesChargeEachInstallmentExactlyOnce() throws Exception {
        List<String> players = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String player = UUID.randomUUID().toString();
            WALLET.silence(player); // no answers: the first attempt stays in flight
            players.add(player);
        }
        // silenced players never get their disbursement credit: answer it by hand
        for (String player : players) {
            ResponseEntity<JsonNode> taken = post(player, "/api/banking/loans",
                    Map.of("bankId", "MINIBANK", "principal", 50_000, "termWeeks", 4));
            JsonNode credit = WALLET.awaitCommands(player, 1).get(0);
            WALLET.answer(player, "wallet.WalletCredited", credit.get("payload").get("requestId").asText(), 50_000,
                    null);
            awaitBody(player, "/api/banking/loans/" + taken.getBody().get("loanId").asText(), "disbursed",
                    l -> "ACTIVE".equals(l.get("status").asText()));
        }
        clock.advance(GAME_WEEK);
        List<Callable<Integer>> runners = List.of(this::chargeEverything, this::chargeEverything,
                () -> { installmentJob.run(); return 0; }, this::chargeEverything, () -> { installmentJob.run(); return 0; });
        inParallel(runners);
        chargeEverything();
        for (String player : players) {
            List<JsonNode> debits = WALLET.awaitCommands(player, 2);
            Thread.sleep(200);
            assertThat(WALLET.commands(player)).as(player).hasSize(2);
            assertThat(debits.get(1).get("payload").get("reason").asText()).isEqualTo("loan.installment");
            assertThat(count("SELECT count(*) FROM banking.installment i JOIN banking.loan l USING (loan_id)"
                    + " WHERE l.player_id = CAST(?1 AS uuid)", player)).isEqualTo(1);
        }
    }

    @Test
    void unansweredRepaymentIsCancelledByThePaymentTimeoutJob() throws Exception {
        String player = UUID.randomUUID().toString();
        String loanId = activeLoan(player, 100_000, 8);
        WALLET.silence(player);
        ResponseEntity<JsonNode> repay = post(player, "/api/banking/loans/" + loanId + "/repayments",
                Map.of("amount", 10_000));
        assertThat(repay.getStatusCode().value()).isEqualTo(202);
        assertThat(post(player, "/api/banking/loans/" + loanId + "/repay-all", null).getBody().get("code").asText())
                .isEqualTo("banking.payment_pending");
        clock.advance(Duration.ofMinutes(5));
        paymentTimeoutJob.run();
        JsonNode loan = awaitBody(player, "/api/banking/loans/" + loanId, "the cancelled repayment",
                l -> !l.get("paymentPending").asBoolean());
        assertThat(loan.get("repayments").get(0).get("status").asText()).isEqualTo("CANCELLED");
    }

    @Test
    void researchUnlockOpensTheBankAndForeignLoansAre404() throws Exception {
        String player = UUID.randomUUID().toString();
        assertThat(post(player, "/api/banking/loans", Map.of("bankId", "HARBOUR", "principal", 50_000,
                "termWeeks", 4)).getBody().get("code").asText()).isEqualTo("banking.bank_locked");
        researchCompleted(player, "GEN-BANK-1", """
                [{"kind":"AUDIT_DISCOUNT_PERCENT","ref":null,"value":10},{"kind":"BANK_UNLOCK","ref":"HARBOUR","value":null},
                 {"kind":"SOMETHING_NEW","ref":"X","value":1}]""");
        awaitBody(player, "/api/banking/banks", "Harbour unlocked",
                b -> b.get(1).get("unlocked").asBoolean() && b.get(1).get("availableToBorrow").asLong() == 8_000_000);
        ResponseEntity<JsonNode> taken = post(player, "/api/banking/loans", Map.of("bankId", "HARBOUR",
                "principal", 50_000, "termWeeks", 4));
        assertThat(taken.getStatusCode().value()).isEqualTo(202);
        String stranger = UUID.randomUUID().toString();
        assertThat(get(stranger, "/api/banking/loans/" + taken.getBody().get("loanId").asText())
                .getStatusCode().value()).isEqualTo(404);
    }
}
