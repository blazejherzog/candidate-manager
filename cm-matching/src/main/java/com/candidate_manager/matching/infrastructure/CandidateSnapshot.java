package com.candidate_manager.matching.infrastructure;

import java.util.List;
import java.util.UUID;

public record CandidateSnapshot(UUID candidateId, UUID userId, Long cityId, boolean willingToRelocate,
                                List<String> workModes, Integer educationRank, String fieldOfStudyCode,
                                Integer experienceRank) {
}
