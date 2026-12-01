package com.candidate_manager.shared.event;

import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

public record HiringRequestCriteria(
        UUID hiringRequestId,
        UUID recruiterUserId,
        Set<UUID> skillIds,
        WorkMode workMode,
        Double latitude,
        Double longitude,
        Integer radiusKm,
        EducationLevel minEducationLevel,
        Set<String> fieldOfStudyCodes,
        ExperienceRange minExperience,
        Instant publishedAt,
        LocalDate openUntil,
        String positionName,
        String description,
        Long cityId) {
}
