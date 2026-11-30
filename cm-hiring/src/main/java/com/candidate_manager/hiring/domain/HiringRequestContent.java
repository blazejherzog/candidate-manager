package com.candidate_manager.hiring.domain;

import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;

import java.util.Set;
import java.util.UUID;

public record HiringRequestContent(
        String positionName,
        String description,
        Set<UUID> skillIds,
        WorkMode workMode,
        Long cityId,
        Integer radiusKm,
        EducationLevel minEducationLevel,
        Set<String> fieldOfStudyCodes,
        ExperienceRange minExperience) {
}
