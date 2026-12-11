package com.airlinemanager.domaincore;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AggregateRootTest {

    record Happened(UUID eventId, Instant occurredAt) implements DomainEvent {
    }

    static class Thing extends AggregateRoot<String> {
        @Override
        public String id() {
            return "t-1";
        }

        void doIt() {
            registerEvent(new Happened(UUID.randomUUID(), Instant.EPOCH));
        }
    }

    @Test
    void pullDomainEventsReturnsRecordedEventsOnce() {
        Thing thing = new Thing();
        thing.doIt();
        thing.doIt();

        assertThat(thing.pullDomainEvents()).hasSize(2);
        assertThat(thing.pullDomainEvents()).isEmpty();
    }

    @Test
    void peekDoesNotClear() {
        Thing thing = new Thing();
        thing.doIt();

        assertThat(thing.peekDomainEvents()).hasSize(1);
        assertThat(thing.pullDomainEvents()).hasSize(1);
    }

    @Test
    void preconditionFailureCarriesCode() {
        assertThatThrownBy(() -> Preconditions.requireNonBlank(" ", "x.blank", "must not be blank"))
                .isInstanceOf(InvariantViolationException.class)
                .extracting(e -> ((DomainException) e).code())
                .isEqualTo("x.blank");
    }
}
