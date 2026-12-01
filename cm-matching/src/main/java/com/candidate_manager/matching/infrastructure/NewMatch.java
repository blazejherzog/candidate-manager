package com.candidate_manager.matching.infrastructure;

import java.util.UUID;

public record NewMatch(UUID matchId, UUID hiringRequestId, UUID candidateUserId, UUID recruiterUserId, String positionName) {
}
