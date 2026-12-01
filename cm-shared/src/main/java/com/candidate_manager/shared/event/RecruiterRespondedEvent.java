package com.candidate_manager.shared.event;

import com.candidate_manager.shared.config.messaging.event.DomainEvent;

import java.time.Instant;
import java.util.UUID;

public record RecruiterRespondedEvent(
        UUID eventId,
        Instant occurredAt,
        UUID matchId,
        UUID hiringRequestId,
        UUID candidateUserId,
        String positionName,
        String companyName,
        boolean confirmed) implements DomainEvent {

    public static final String EXCHANGE = "cm.matching";
    public static final String ROUTING_KEY = "matching.recruiter-responded";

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
        return "RecruiterRespondedEvent[eventId=%s, matchId=%s]".formatted(eventId, matchId);
    }
}
