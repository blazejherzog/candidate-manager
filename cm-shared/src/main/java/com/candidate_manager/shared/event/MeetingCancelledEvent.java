package com.candidate_manager.shared.event;

import com.candidate_manager.shared.config.messaging.event.DomainEvent;

import java.time.Instant;
import java.util.UUID;

public record MeetingCancelledEvent(
        UUID eventId,
        Instant occurredAt,
        UUID proposalId,
        UUID matchId,
        UUID hiringRequestId,
        UUID recruiterUserId,
        UUID candidateUserId,
        MeetingParty cancelledBy,
        String positionName,
        String companyName) implements DomainEvent {

    public static final String EXCHANGE = "cm.meeting";
    public static final String ROUTING_KEY = "meeting.cancelled";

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
        return "MeetingCancelledEvent[eventId=%s, proposalId=%s]".formatted(eventId, proposalId);
    }
}
