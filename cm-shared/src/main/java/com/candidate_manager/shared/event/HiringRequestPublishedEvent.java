package com.candidate_manager.shared.event;

import com.candidate_manager.shared.config.messaging.event.DomainEvent;

import java.time.Instant;
import java.util.UUID;

public record HiringRequestPublishedEvent(UUID eventId, Instant occurredAt, HiringRequestCriteria criteria) implements DomainEvent {

    public static final String EXCHANGE = "cm.hiring";
    public static final String ROUTING_KEY = "hiring.request-published";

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
        return "HiringRequestPublishedEvent[eventId=%s, hiringRequestId=%s]".formatted(eventId, criteria.hiringRequestId());
    }
}
