package com.candidate_manager.shared.event;

import com.candidate_manager.shared.config.messaging.event.DomainEvent;

import java.time.Instant;
import java.util.UUID;

public record EmployerVerificationDecidedEvent(UUID eventId, Instant occurredAt, UUID employerId, UUID recruiterUserId,
                                               String companyName, boolean approved) implements DomainEvent {

    public static final String EXCHANGE = "cm.employer";
    public static final String ROUTING_KEY = "employer.verification-decided";

    @Override
    public UUID getEventId() {
        return eventId;
    }

    @Override
    public Instant getOccurredAt() {
        return occurredAt;
    }

    @Override
    public String getExchange() {
        return EXCHANGE;
    }

    @Override
    public String getRoutingKey() {
        return ROUTING_KEY;
    }

    @Override
    public String toString() {
        return "EmployerVerificationDecidedEvent[eventId=%s, employerId=%s, approved=%s]".formatted(eventId, employerId, approved);
    }
}
