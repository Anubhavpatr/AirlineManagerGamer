package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.homeview.application.port.in.HubOpenedFact;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.domain.model.Coordinates;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Parsing of the frozen {@code network.hub.events.v1} contract (ADR 0014), without Kafka or Spring. */
class HubEventsListenerTest {

    final List<HubOpenedFact> opened = new ArrayList<>();
    final HubEventsListener listener = new HubEventsListener(fact -> {
        opened.add(fact);
        return ProjectionOutcome.APPLIED;
    }, new EnvelopeReader(JsonMapper.builder().findAndAddModules().build()));

    final UUID eventId = UUID.randomUUID();
    final String hubId = UUID.randomUUID().toString();
    final String playerId = UUID.randomUUID().toString();

    String event(String type, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"Hub","aggregateId":"%s",
                 "occurredAt":"2026-12-12T04:14:51Z","producer":"network-service","payload":%s}
                """.formatted(eventId, type, version, hubId, payload);
    }

    /** {@code network.HubOpened} v1: hubId, playerId, iata, latitude, longitude, runwayCategory, free, price. */
    String hubOpened(String iata, String latitude) {
        return """
                {"hubId":"%s","playerId":"%s","iata":"%s","latitude":%s,"longitude":55.3644,
                 "runwayCategory":10,"free":true,"price":0,"futureField":"x"}"""
                .formatted(hubId, playerId, iata, latitude);
    }

    void receive(String value) throws JsonProcessingException {
        listener.onHubEvent(new ConsumerRecord<>(NetworkEvents.HUB_TOPIC, 0, 0L, playerId, value));
    }

    @Test
    void hubOpenedBecomesAHubOnHome() throws Exception {
        receive(event("network.HubOpened", 1, hubOpened("DXB", "25.2528")));

        assertThat(opened).singleElement().satisfies(f -> {
            assertThat(f.eventId()).isEqualTo(eventId);
            assertThat(f.occurredAt()).isEqualTo(Instant.parse("2026-12-12T04:14:51Z"));
            assertThat(f.hub().id().toString()).isEqualTo(hubId);
            assertThat(f.hub().playerId().toString()).isEqualTo(playerId);
            assertThat(f.hub().iata().code()).isEqualTo("DXB");
            assertThat(f.hub().position()).isEqualTo(new Coordinates(25.2528, 55.3644));
        });
    }

    @Test
    void wholeNumberCoordinatesAreAccepted() throws Exception {
        receive(event("network.HubOpened", 1, hubOpened("DXB", "25")));

        assertThat(opened).singleElement().satisfies(f -> assertThat(f.hub().position().lat()).isEqualTo(25.0));
    }

    @Test
    void hubPurchaseCancelledAndOtherTypesAreIgnored() throws Exception {
        receive(event("network.HubPurchaseCancelled", 1, """
                {"hubId":"%s","playerId":"%s","iata":"DXB","reason":"wallet.insufficient_funds"}"""
                .formatted(hubId, playerId)));
        receive(event("network.HubPurchaseRequested", 1, "{}"));
        receive(event("network.SomethingNew", 7, "{}"));

        assertThat(opened).isEmpty();
    }

    @Test
    void anUnknownVersionIsUnprocessable() {
        assertThatThrownBy(() -> receive(event("network.HubOpened", 2, hubOpened("DXB", "25.2528"))))
                .isInstanceOf(UnprocessableEventException.class);
    }

    @Test
    void badPayloadsAreNotRetryable() {
        assertThatThrownBy(() -> receive(event("network.HubOpened", 1, hubOpened("DXB", "null"))))
                .isInstanceOf(UnprocessableEventException.class).hasMessageContaining("latitude");
        assertThatThrownBy(() -> receive(event("network.HubOpened", 1, """
                {"hubId":"%s","playerId":"%s","iata":"DXB","latitude":25.2}""".formatted(hubId, playerId))))
                .isInstanceOf(UnprocessableEventException.class).hasMessageContaining("longitude");
        assertThatThrownBy(() -> receive(event("network.HubOpened", 1, hubOpened("dxb", "25.2528"))))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> receive(event("network.HubOpened", 1, hubOpened("DXB", "-90.5"))))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> receive(event("network.HubOpened", 1, """
                {"hubId":"hub-1","playerId":"%s","iata":"DXB","latitude":25.2,"longitude":55.3}""".formatted(playerId))))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> receive(event("network.HubOpened", 1, """
                {"hubId":"%s","iata":"DXB","latitude":25.2,"longitude":55.3}""".formatted(hubId))))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> receive("this is not json")).isInstanceOf(JsonProcessingException.class);
        assertThat(opened).isEmpty();
    }
}
