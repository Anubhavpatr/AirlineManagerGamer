package com.airlinemanager.progression.adapter.out.messaging;

import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.progression.adapter.out.messaging.ProgressionPayloads.CharacteristicPointsAllocatedPayloadV1;
import com.airlinemanager.progression.adapter.out.messaging.ProgressionPayloads.RankRecordedPayloadV1;
import com.airlinemanager.progression.adapter.out.messaging.ProgressionPayloads.StarsChangedPayloadV1;
import com.airlinemanager.progression.domain.event.CharacteristicPointsAllocated;
import com.airlinemanager.progression.domain.event.RankRecorded;
import com.airlinemanager.progression.domain.event.StarsChanged;
import com.airlinemanager.progression.domain.model.Characteristic;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.Tier;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The three frozen payloads on {@code progression.standing.events.v1}, keyed by player. */
class OutboxDomainEventPublisherTest {

    static final PlayerId PLAYER = new PlayerId(UUID.fromString("11111111-1111-1111-1111-111111111111"));
    static final Instant AT = Instant.parse("2026-12-14T10:00:00Z");
    static final LocalDate DAY = LocalDate.parse("2026-12-20");

    @Test
    void starsChanged() {
        StarsChanged e = new StarsChanged(UUID.randomUUID(), AT, PLAYER, DAY, 2, null, Tier.REGIONAL, 20_000);
        OutboxMessage m = OutboxDomainEventPublisher.toOutboxMessage(e);
        assertThat(m.eventType()).isEqualTo("progression.StarsChanged");
        assertThat(m.topic()).isEqualTo("progression.standing.events.v1");
        assertThat(m.aggregateId()).isEqualTo(PLAYER.toString());
        assertThat(m.eventVersion()).isEqualTo(1);
        assertThat(m.payload()).isEqualTo(new StarsChangedPayloadV1(PLAYER.toString(), "2026-12-20", 2, null,
                "REGIONAL", 20_000));
    }

    @Test
    void rankRecorded() {
        RankRecorded e = new RankRecorded(UUID.randomUUID(), AT, PLAYER, DAY, 3, 5, 12, -100, 0, Tier.NONE);
        OutboxMessage m = OutboxDomainEventPublisher.toOutboxMessage(e);
        assertThat(m.eventType()).isEqualTo("progression.RankRecorded");
        assertThat(m.payload()).isEqualTo(new RankRecordedPayloadV1(PLAYER.toString(), "2026-12-20", 3, 5, 12, -100,
                0, "NONE"));
    }

    @Test
    void characteristicPointsAllocated() {
        CharacteristicPointsAllocated e = new CharacteristicPointsAllocated(UUID.randomUUID(), AT, PLAYER,
                Characteristic.EXTRAS, 20, 40, 10, AT);
        OutboxMessage m = OutboxDomainEventPublisher.toOutboxMessage(e);
        assertThat(m.eventType()).isEqualTo("progression.CharacteristicPointsAllocated");
        assertThat(m.topic()).isEqualTo("progression.standing.events.v1");
        assertThat(m.payload()).isEqualTo(new CharacteristicPointsAllocatedPayloadV1(PLAYER.toString(), "EXTRAS", 20,
                40, 10, "2026-12-14T10:00:00Z"));
    }
}
