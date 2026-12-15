package com.airlinemanager.operations;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The V1 migration, the replicas built from real producer payloads, and the market API. */
class ReplicasAndMarketsIntegrationTest extends OperationsIntegrationTestSupport {

    @Test
    void theV1MigrationIsAppliedWithEveryTable() {
        assertThat(count("SELECT count(*) FROM operations.flyway_schema_history WHERE version = '1' AND success"))
                .isEqualTo(1);
        for (String table : List.of("route_market", "fares_history", "flown_aircraft", "daily_result", "route_day_line",
                "settlement_cursor", "market_study", "game_clock", "outbox_event", "processed_event", "job_lease")) {
            assertThat(count("SELECT count(*) FROM information_schema.tables WHERE table_schema = 'operations'"
                    + " AND table_name = ?1", table)).as(table).isEqualTo(1);
        }
    }

    @Test
    void round7PayloadsBuildAMarketWithItsAircraft() throws Exception {
        String player = UUID.randomUUID().toString();
        String route = UUID.randomUUID().toString();
        String aircraft = UUID.randomUUID().toString();

        routeOpened(player, route, 1000, 10, 10);
        aircraftAssigned(player, aircraft, route, 100, 0, 0, 1000, DAILY_AT_2359);

        JsonNode market = awaitBody(player, "/api/operations/routes/" + route, "the aircraft on the market",
                m -> m.get("aircraft").size() == 1);
        assertThat(market.get("fares").get("economy").asLong()).isEqualTo(130);
        assertThat(market.get("referenceFares").get("first").asLong()).isEqualTo(585);
        // base 6,000 a week; the aircraft flies 42 % of the week, so RELIABILITY is 1000: + 5 % (round 9, ADR 0031)
        assertThat(market.get("demandPerDay").get("economy").asLong()).isEqualTo(900);
        assertThat(market.get("offeredSeatsPerDay").get("economy").asLong()).isEqualTo(100);
        assertThat(market.get("aircraft").get(0).get("aircraftId").asText()).isEqualTo(aircraft);
        assertThat(market.get("aircraft").get(0).get("departuresPerWeek").asInt()).isEqualTo(7);
        assertThat(count("SELECT count(*) FROM operations.flown_aircraft WHERE aircraft_id = CAST(?1 AS uuid)"
                + " AND cardinality(departures) = 7", aircraft)).isEqualTo(1);

        ResponseEntity<JsonNode> list = get(player, "/api/operations/routes");
        assertThat(list.getBody()).hasSize(1);
        assertThat(list.getBody().get(0).has("aircraft")).isFalse();
        assertThat(get(UUID.randomUUID().toString(), "/api/operations/routes/" + route).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void payloadsFromBeforeRound7StillWork() throws Exception {
        String player = UUID.randomUUID().toString();
        String route = UUID.randomUUID().toString();
        String oldAircraft = UUID.randomUUID().toString();
        String newAircraft = UUID.randomUUID().toString();

        routeOpened(player, route, 1000, null, null);
        aircraftAssignedRound6(player, oldAircraft, route, DAILY_AT_2359);
        aircraftAssigned(player, newAircraft, route, 50, 0, 0, 1000, DAILY_AT_2359); // same partition, after it

        JsonNode market = awaitBody(player, "/api/operations/routes/" + route, "the round 7 aircraft",
                m -> m.get("aircraft").size() >= 1);
        // sizes 5 × 5: base 1,500 a week, + 5 % for RELIABILITY 1000 (round 9, ADR 0031): 225 a day
        assertThat(market.get("demandPerDay").get("economy").asLong()).isEqualTo(225);
        assertThat(market.get("aircraft")).hasSize(1);
        assertThat(market.get("aircraft").get(0).get("aircraftId").asText()).isEqualTo(newAircraft);
    }

    @Test
    void faresChangeOnceAWayAndAreAnnounced() throws Exception {
        String player = UUID.randomUUID().toString();
        String route = UUID.randomUUID().toString();
        routeOpened(player, route, 1000, 10, 10);
        awaitBody(player, "/api/operations/routes/" + route, "the market", m -> true);

        ResponseEntity<JsonNode> changed = put(player, "/api/operations/routes/" + route + "/fares",
                Map.of("economy", 100, "business", 300, "first", 500));
        assertThat(changed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(changed.getBody().get("fares").get("economy").asLong()).isEqualTo(100);

        ResponseEntity<JsonNode> again = put(player, "/api/operations/routes/" + route + "/fares",
                Map.of("economy", 110, "business", 300, "first", 500));
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(again.getBody().get("code").asText()).isEqualTo("operations.fare_change_cooldown");

        ResponseEntity<JsonNode> outOfRange = put(player, "/api/operations/routes/" + route + "/fares",
                Map.of("economy", 1000, "business", 300, "first", 500));
        assertThat(outOfRange.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        JsonNode event = events(MARKET_EVENTS, player, 1).get(0);
        assertThat(event.get("eventType").asText()).isEqualTo("operations.FaresChanged");
        assertThat(event.get("payload").get("routeId").asText()).isEqualTo(route);
        assertThat(event.get("payload").get("economy").asLong()).isEqualTo(100);
        assertThat(event.get("payload").get("effectiveFromGameDay").asText()).matches("\\d{4}-\\d{2}-\\d{2}");
    }

    @Test
    void aClosedRouteLeavesTheList() throws Exception {
        String player = UUID.randomUUID().toString();
        String route = UUID.randomUUID().toString();
        routeOpened(player, route, 1000, 10, 10);
        awaitBody(player, "/api/operations/routes/" + route, "the market", m -> true);

        routeClosed(player, route);

        await("the route to close", () -> get(player, "/api/operations/routes/" + route).getStatusCode()
                == HttpStatus.NOT_FOUND);
        assertThat(get(player, "/api/operations/routes").getBody()).isEmpty();
    }
}
