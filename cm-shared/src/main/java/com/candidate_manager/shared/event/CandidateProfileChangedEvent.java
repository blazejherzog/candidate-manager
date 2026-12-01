package com.candidate_manager.shared.event;

import com.candidate_manager.shared.config.messaging.event.DomainEvent;
import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record CandidateProfileChangedEvent(
        UUID eventId,
        Instant occurredAt,
        UUID candidateId,
        long profileVersion,
        boolean complete,
        Double latitude,
        Double longitude,
        boolean willingToRelocate,
        Set<WorkMode> workModes,
        Set<UUID> skillIds,
        EducationLevel educationLevel,
        String fieldOfStudyCode,
        ExperienceRange experience,
        UUID userId,
        Long cityId) implements DomainEvent {

    public static final String EXCHANGE = "cm.candidate";
    public static final String ROUTING_KEY = "candidate.profile-changed";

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
        return "CandidateProfileChangedEvent[eventId=%s, candidateId=%s, profileVersion=%d]"
                .formatted(eventId, candidateId, profileVersion);
    }
}
