package com.candidate_manager.shared.directory;

import java.util.UUID;

public record ConfirmedMatch(UUID matchId, UUID hiringRequestId, String positionName, UUID recruiterUserId,
                             UUID candidateId, UUID candidateUserId) {
}
