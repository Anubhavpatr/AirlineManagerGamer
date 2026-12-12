package com.airlinemanager.operations;

import com.airlinemanager.operations.adapter.in.scheduling.SettlementJob;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

/** Settlement against real Postgres and Kafka, with the fake wallet answering. */
class SettlementIntegrationTest extends OperationsIntegrationTestSupport {

    @Autowired SettlementJob settlementJob;

    private String flyingPlayer(int economySeats) throws InterruptedException {
        String player = UUID.randomUUID().toString();
        String route = UUID.randomUUID().toString();
        String aircraft = UUID.randomUUID().toString();
        routeOpened(player, route, 1000, 10, 10);
        aircraftAssigned(player, aircraft, route, economySeats, 0, 0, 1000, DAILY_AT_2359);
        await("the replicas of " + player, () -> count("SELECT count(*) FROM operations.flown_aircraft"
                + " WHERE player_id = CAST(?1 AS uuid)", player) == 1
                && count("SELECT count(*) FROM operations.settlement_cursor WHERE player_id = CAST(?1 AS uuid)", player) == 1);
        return player;
    }

    @Test
    void concurrentSettlersSettleEachPlayerDayExactlyOnce() throws Exception {
        List<String> players = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            players.add(flyingPlayer(100));
        }
        clock.advance(Duration.ofDays(3)); // the opening day and the two after it are complete

        List<Callable<Integer>> settlers = List.of(this::settleEverything, this::settleEverything,
                () -> { settlementJob.run(); return 0; }, this::settleEverything);
        inParallel(settlers);
        settleEverything(); // whatever a busy player left over

        for (String player : players) {
            assertThat(count("SELECT count(*) FROM operations.daily_result WHERE player_id = CAST(?1 AS uuid)", player))
                    .as(player).isEqualTo(3);
            assertThat(count("SELECT count(DISTINCT game_day) FROM operations.daily_result"
                    + " WHERE player_id = CAST(?1 AS uuid)", player)).isEqualTo(3);
            List<JsonNode> credits = WALLET.awaitCommands(player, 3);
            assertThat(credits).allSatisfy(c -> {
                assertThat(c.get("eventType").asText()).isEqualTo("wallet.CreditRequested");
                assertThat(c.get("payload").get("reason").asText()).isEqualTo("flight.revenue");
                assertThat(c.get("payload").get("amount").asLong()).isEqualTo(16_800);
            });
            assertThat(requestIds(credits)).hasSize(3);
        }
        Thread.sleep(2_000); // nothing more arrives
        for (String player : players) {
            assertThat(WALLET.commands(player)).hasSize(3);
            JsonNode results = awaitBody(player, "/api/operations/results?days=7", "three settled days",
                    r -> r.size() == 3 && r.findValuesAsText("status").stream().allMatch("SETTLED"::equals));
            assertThat(results.get(0).get("profit").asLong()).isEqualTo(16_800);
            assertThat(results.get(0).get("gameDay").asText()).isGreaterThan(results.get(1).get("gameDay").asText());
            List<JsonNode> settled = events(RESULT_EVENTS, player, 3);
            assertThat(settled).allSatisfy(e -> assertThat(e.get("eventType").asText())
                    .isEqualTo("operations.DailyResultSettled"));
        }
    }

    @Test
    void aRefusedLossIsUnpaidAndCarriedIntoTheNextDay() throws Exception {
        String player = flyingPlayer(1); // one seat, fees for a whole aircraft: a loss every day
        WALLET.setCash(player, 0);
        clock.advance(Duration.ofDays(1));
        settleEverything();

        JsonNode first = awaitBody(player, "/api/operations/results", "the first day unpaid",
                r -> r.size() == 1 && "UNPAID".equals(r.get(0).get("status").asText())).get(0);
        long firstLoss = -first.get("profit").asLong();
        assertThat(firstLoss).isPositive();
        JsonNode unpaid = events(RESULT_EVENTS, player, 1).get(0);
        assertThat(unpaid.get("eventType").asText()).isEqualTo("operations.DailyResultUnpaid");
        assertThat(unpaid.get("payload").get("amount").asLong()).isEqualTo(firstLoss);
        await("the carried loss", () -> count("SELECT carried_loss FROM operations.settlement_cursor"
                + " WHERE player_id = CAST(?1 AS uuid)", player) == firstLoss);

        WALLET.setCash(player, STARTING_CASH);
        clock.advance(Duration.ofDays(1));
        settleEverything();

        JsonNode second = awaitBody(player, "/api/operations/results", "the second day settled",
                r -> r.size() == 2 && "SETTLED".equals(r.get(0).get("status").asText())).get(0);
        assertThat(second.get("carriedLoss").asLong()).isEqualTo(firstLoss);
        List<JsonNode> debits = WALLET.awaitCommands(player, 2);
        assertThat(debits).allSatisfy(d -> {
            assertThat(d.get("eventType").asText()).isEqualTo("wallet.DebitRequested");
            assertThat(d.get("payload").get("reason").asText()).isEqualTo("flight.loss");
        });
        assertThat(debits.get(1).get("payload").get("amount").asLong())
                .isEqualTo(firstLoss - second.get("profit").asLong());
        assertThat(count("SELECT carried_loss FROM operations.settlement_cursor WHERE player_id = CAST(?1 AS uuid)",
                player)).isZero();
    }
}
