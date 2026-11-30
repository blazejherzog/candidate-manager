package com.candidate_manager.hiring.application;

import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public record HiringRequestChange(
        String positionName,
        String description,
        Set<UUID> skillIds,
        List<String> customSkills,
        WorkMode workMode,
        Long cityId,
        Integer radiusKm,
        EducationLevel minEducationLevel,
        Set<String> fieldOfStudyCodes,
        ExperienceRange minExperience) {
}
