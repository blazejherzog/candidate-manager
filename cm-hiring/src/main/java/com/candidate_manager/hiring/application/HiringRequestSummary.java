package com.candidate_manager.hiring.application;

import com.candidate_manager.hiring.domain.HiringRequestState;
import com.candidate_manager.shared.profile.WorkMode;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record HiringRequestSummary(
        UUID id,
        String positionName,
        HiringRequestState state,
        WorkMode workMode,
        String cityName,
        int skillCount,
        Instant publishedAt,
        LocalDate openUntil,
        Instant updatedAt,
        long version) {
}
