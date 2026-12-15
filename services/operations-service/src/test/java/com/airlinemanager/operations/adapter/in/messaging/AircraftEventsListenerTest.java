package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.ReplicateFlownAircraftUseCase;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Round 13 (U-d): operations flies passenger aircraft only; a freighter's assignment is ignored. */
class AircraftEventsListenerTest {

    final ReplicateFlownAircraftUseCase replicate = mock(ReplicateFlownAircraftUseCase.class);
    final AircraftEventsListener listener = new AircraftEventsListener(replicate,
            new EnvelopeReader(JsonMapper.builder().findAndAddModules().build()));

    void assigned(int economy, String cargoTonnes) throws Exception {
        String player = UUID.randomUUID().toString();
        listener.onAircraftEvent(new ConsumerRecord<>(ConsumedTopics.AIRCRAFT_EVENTS, 0, 0L, player, """
                {"eventId":"%s","eventType":"fleet.AircraftAssigned","eventVersion":1,"aggregateType":"Aircraft",
                 "aggregateId":"%s","occurredAt":"2026-12-14T04:14:51Z","producer":"fleet-service","payload":
                 {"aircraftId":"%s","playerId":"%s","routeId":"%s","weeklyRotations":1,"departures":[480],
                  "economy":%d,"business":0,"first":0,"cruiseKmh":800,"roundTripMinutes":1020,"distanceKm":5000%s}}
                """.formatted(UUID.randomUUID(), player, UUID.randomUUID(), player, UUID.randomUUID(), economy,
                cargoTonnes)));
    }

    @Test
    void aFreightersAssignmentIsIgnored() throws Exception {
        assigned(0, ",\"cargoTonnes\":60");
        verifyNoInteractions(replicate);
    }

    @Test
    void aPassengerAircraftOpensASegmentWithOrWithoutTheField() throws Exception {
        assigned(150, ",\"cargoTonnes\":0");
        assigned(151, ",\"cargoTonnes\":null");
        assigned(152, "");
        for (int seats : new int[]{150, 151, 152}) {
            verify(replicate).aircraftAssigned(argThat(f -> f != null && f.supply() != null
                    && f.supply().seats().economy() == seats));
        }
    }
}
