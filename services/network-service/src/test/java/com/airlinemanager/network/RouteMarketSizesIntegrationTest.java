package com.airlinemanager.network;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round 7 (ADR 0023) end to end: the World ACL reads {@code marketSize}, the route stores both sizes
 * when it is requested ({@code V7}) and {@code network.RouteOpened} publishes them; a route whose
 * airports World sent without a size publishes none. The network audit endpoints are deprecated
 * but keep working.
 */
@Tag("integration")
class RouteMarketSizesIntegrationTest extends NetworkIntegrationTestSupport {

    @Test
    void routeOpenedCarriesBothMarketSizes() throws Exception {
        String player = UUID.randomUUID().toString();
        freeHub(player, "DXB");

        String routeId = open(player, "DXB", "LHR").getBody().get("routeId").asText();
        awaitStatus(player, routeId, "ACTIVE");

        assertThat(storedSizes(routeId)).containsExactly(10, 10);
        JsonNode opened = opened(player);
        assertThat(opened.at("/payload/fromMarketSize").asInt()).isEqualTo(10);
        assertThat(opened.at("/payload/toMarketSize").asInt()).isEqualTo(10);
        assertThat(opened.get("eventVersion").asInt()).isEqualTo(1);
    }

    @Test
    void routeOpenedWithoutSizesWhenWorldSentNone() throws Exception {
        String player = UUID.randomUUID().toString();
        freeHub(player, "NRT");

        String routeId = open(player, "NRT", "ICN").getBody().get("routeId").asText();
        awaitStatus(player, routeId, "ACTIVE");

        assertThat(storedSizes(routeId)).containsExactly(null, null);
        JsonNode payload = opened(player).get("payload");
        assertThat(payload.has("fromMarketSize")).isFalse();
        assertThat(payload.has("toMarketSize")).isFalse();
        assertThat(payload.get("from").asText()).isEqualTo("NRT");
        assertThat(payload.get("distanceKm").asLong()).isPositive();
    }

    @Test
    void oneKnownSizeIsPublishedAlone() throws Exception {
        String player = UUID.randomUUID().toString();
        freeHub(player, "NRT");

        String routeId = open(player, "NRT", "JFK").getBody().get("routeId").asText();
        awaitStatus(player, routeId, "ACTIVE");

        assertThat(storedSizes(routeId)).containsExactly(null, 10);
        JsonNode payload = opened(player).get("payload");
        assertThat(payload.has("fromMarketSize")).isFalse();
        assertThat(payload.get("toMarketSize").asInt()).isEqualTo(10);
    }

    @Test
    void theNetworkAuditEndpointsAreDeprecatedButStillWork() {
        String player = UUID.randomUUID().toString();
        freeHub(player, "DXB");

        ResponseEntity<JsonNode> requested = requestAudit(player, "DXB", "LHR");
        assertThat(requested.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(requested.getHeaders().getFirst("Deprecation")).isEqualTo("true");
        assertThat(requested.getHeaders().getFirst("Link"))
                .isEqualTo("</api/operations/audits>; rel=\"successor-version\"");

        ResponseEntity<JsonNode> list = get(player, "/api/network/audits");
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getHeaders().getFirst("Deprecation")).isEqualTo("true");
        assertThat(list.getBody().size()).isEqualTo(1);
    }

    private JsonNode opened(String player) throws InterruptedException {
        List<JsonNode> events = routeEvents(player, 2);
        return events.stream().filter(e -> "network.RouteOpened".equals(e.get("eventType").asText()))
                .findFirst().orElseThrow();
    }

    private List<Integer> storedSizes(String routeId) {
        Object[] row = tx.execute(s -> (Object[]) entityManager.createNativeQuery(
                        "SELECT from_market_size, to_market_size FROM network.route WHERE route_id = CAST(:id AS uuid)")
                .setParameter("id", routeId).getSingleResult());
        return java.util.Arrays.stream(row).map(v -> v == null ? null : ((Number) v).intValue()).toList();
    }
}
