package com.airlinemanager.banking;

import com.airlinemanager.banking.application.port.in.JudgeForecastsUseCase;
import com.airlinemanager.banking.application.port.out.GameClockRepository;
import com.airlinemanager.banking.application.port.out.StructuralProfits;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.fasterxml.jackson.databind.JsonNode;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round 12 part 2 (brief "Tests CI must run", Testcontainers): banking {@code V2} on existing rows (they become
 * {@code EXPRESS}), a market loan end to end through the operations results listener, and two concurrent results
 * judging one forecast once.
 */
class MarketLoansIntegrationTest extends BankingIntegrationTestSupport {

    @Autowired JudgeForecastsUseCase judge;
    @Autowired StructuralProfits profits;

    @Autowired GameClockRepository clocks;

    /** Today's game day as banking sees it. */
    private LocalDate today() {
        return clocks.current().gameDayAt(clock.instant());
    }

    private Map<String, Object> marketLoan(long principal, long forecast) {
        return Map.of("bankId", "MINIBANK", "principal", principal, "termWeeks", 4, "forecast", forecast);
    }

    @Test
    void v2MakesExistingLoansExpress() throws Exception {
        String schema = "banking_v2check_" + UUID.randomUUID().toString().substring(0, 8);
        Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas(schema).defaultSchema(schema).locations("classpath:db/migration").target("1").load().migrate();
        try (Connection c = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()); Statement s = c.createStatement()) {
            s.execute("INSERT INTO " + schema + ".loan (loan_id, player_id, bank_id, principal, annual_rate_bp, charges,"
                    + " total, term_weeks, weekly_payment, remaining, weeks_left, status, disburse_request_id,"
                    + " requested_at, disbursed_at, scheduled_due_at, next_attempt_at)"
                    + " VALUES (gen_random_uuid(), gen_random_uuid(), 'MINIBANK', 100000, 1000, 0, 100000, 4, 25000,"
                    + " 100000, 4, 'ACTIVE', gen_random_uuid(), now(), now(), now(), now())");
            Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                    .schemas(schema).defaultSchema(schema).locations("classpath:db/migration").load().migrate();
            try (ResultSet rs = s.executeQuery("SELECT kind FROM " + schema + ".loan")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString(1)).isEqualTo("EXPRESS");
            }
            try (ResultSet rs = s.executeQuery("SELECT count(*) FROM " + schema + ".credit_rating")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getLong(1)).isZero();
            }
        }
    }

    @Test
    void aMarketLoanIsTakenAndItsForecastJudgedOnItsDay() throws Exception {
        String player = UUID.randomUUID().toString();
        JsonNode rating = get(player, "/api/banking/rating").getBody();
        assertThat(rating.get("rating").asText()).isEqualTo("BB");
        assertThat(rating.get("score").asInt()).isEqualTo(25);
        assertThat(post(player, "/api/banking/market-loans", marketLoan(100_000, 50_000)).getBody().get("code")
                .asText()).isEqualTo("banking.no_results_yet");

        LocalDate today = today();
        dailyResultSettled(player, today.minusDays(1), 40_000);
        await("the structural profit to be recorded",
                () -> count("SELECT count(*) FROM banking.structural_profit_day WHERE player_id = ?1",
                        UUID.fromString(player)) == 1);
        JsonNode quote = get(player, "/api/banking/market-quote?bankId=MINIBANK&principal=100000&termWeeks=4").getBody();
        assertThat(quote.get("rating").asText()).isEqualTo("BB");
        assertThat(quote.get("ratingAdjustmentBp").asInt()).isEqualTo(100);

        ResponseEntity<JsonNode> taken = post(player, "/api/banking/market-loans", marketLoan(100_000, 50_000));
        assertThat(taken.getStatusCode().value()).isEqualTo(202);
        assertThat(taken.getBody().get("kind").asText()).isEqualTo("MARKET");
        assertThat(taken.getBody().get("forecast").get("forecastGameDay").asText())
                .isEqualTo(today.plusDays(8).toString());
        String loanId = taken.getBody().get("loanId").asText();
        awaitBody(player, "/api/banking/loans/" + loanId, "the market loan to be disbursed",
                l -> "ACTIVE".equals(l.get("status").asText()) && "MARKET".equals(l.get("kind").asText()));
        assertThat(WALLET.awaitCommands(player, 1).get(0).get("payload").get("reason").asText())
                .isEqualTo("loan.disbursement");

        ResponseEntity<JsonNode> second = post(player, "/api/banking/market-loans", marketLoan(100_000, 50_000));
        assertThat(second.getStatusCode().value()).isEqualTo(409);
        assertThat(second.getBody().get("code").asText()).isEqualTo("banking.forecast_pending");
        assertThat(get(player, "/api/banking/rating").getBody().get("pending").get("loanId").asText())
                .isEqualTo(loanId);

        dailyResultSettled(player, today.plusDays(8), 52_000); // met within 10 %: +4
        JsonNode judged = awaitBody(player, "/api/banking/rating", "the forecast to be judged",
                r -> r.get("judgements").size() == 1);
        assertThat(judged.get("score").asInt()).isEqualTo(29);
        assertThat(judged.get("pending").isNull()).isTrue();
        assertThat(judged.get("judgements").get(0).get("actual").asLong()).isEqualTo(52_000);
        assertThat(judged.get("judgements").get(0).get("scoreChange").asInt()).isEqualTo(4);
        JsonNode loan = get(player, "/api/banking/loans/" + loanId).getBody();
        assertThat(loan.get("forecast").get("scoreChange").asInt()).isEqualTo(4);

        // over capacity: BB allows 500,000 of market principal outstanding
        ResponseEntity<JsonNode> over = post(player, "/api/banking/market-loans", marketLoan(450_000, 1));
        assertThat(over.getStatusCode().value()).isEqualTo(409);
        assertThat(over.getBody().get("code").asText()).isEqualTo("banking.market_capacity_exceeded");
        assertThat(over.getBody().get("capacity").asLong()).isEqualTo(500_000);
    }

    @Test
    void twoConcurrentResultsJudgeOneForecastOnce() throws Exception {
        String player = UUID.randomUUID().toString();
        PlayerId id = PlayerId.of(player);
        LocalDate today = today();
        tx.executeWithoutResult(s -> profits.insertIfAbsent(id, today, 1));
        ResponseEntity<JsonNode> taken = post(player, "/api/banking/market-loans", marketLoan(100_000, 10_000));
        assertThat(taken.getStatusCode().value()).isEqualTo(202);
        LocalDate day = today.plusDays(8);
        tx.executeWithoutResult(s -> profits.insertIfAbsent(id, day, 10_000));

        List<Callable<Integer>> judgements = List.of(() -> judge.judge(id, day), () -> judge.judge(id, day.plusDays(1)),
                () -> judge.judge(id, day), () -> judge.judge(id, day.plusDays(2)));
        List<Integer> judged = inParallel(judgements);

        assertThat(judged.stream().mapToInt(Integer::intValue).sum()).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM banking.market_forecast WHERE player_id = ?1 AND judged_at IS NOT NULL",
                UUID.fromString(player))).isEqualTo(1);
        assertThat(count("SELECT score FROM banking.credit_rating WHERE player_id = ?1", UUID.fromString(player)))
                .isEqualTo(29);
    }
}
