package com.candidate_manager.meeting.domain;

import java.util.UUID;

public record MeetingParticipants(UUID matchId, UUID hiringRequestId, String positionName, UUID recruiterUserId,
                                  UUID candidateId, UUID candidateUserId, String companyName) {
}
