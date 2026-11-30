package com.candidate_manager.hiring.application;

import com.candidate_manager.hiring.domain.HiringRequestState;
import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record HiringRequestDetails(
        UUID id,
        String positionName,
        String description,
        List<RequestSkill> skills,
        WorkMode workMode,
        RequestCity city,
        Integer radiusKm,
        EducationLevel minEducationLevel,
        List<RequestFieldOfStudy> fieldsOfStudy,
        ExperienceRange minExperience,
        HiringRequestState state,
        Instant publishedAt,
        LocalDate openUntil,
        Instant closedAt,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
