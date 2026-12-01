package com.candidate_manager.shared.event;

import com.candidate_manager.shared.config.messaging.event.DomainEvent;

import java.time.Instant;
import java.util.UUID;

public record SkillMergedEvent(UUID eventId, Instant occurredAt, UUID customSkillId, UUID catalogSkillId) implements DomainEvent {

    public static final String EXCHANGE = "cm.catalog";
    public static final String ROUTING_KEY = "catalog.skill-merged";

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
        return "SkillMergedEvent[eventId=%s, customSkillId=%s, catalogSkillId=%s]".formatted(eventId, customSkillId, catalogSkillId);
    }
}
