package com.candidate_manager.matching.application;

import java.util.UUID;

public record MatchSummary(UUID hiringRequestId, int matchedCandidates) {
}
