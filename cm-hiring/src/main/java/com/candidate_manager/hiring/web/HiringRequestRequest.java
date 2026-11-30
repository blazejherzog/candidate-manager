package com.candidate_manager.hiring.web;

import com.candidate_manager.hiring.application.HiringRequestChange;
import com.candidate_manager.hiring.application.HiringRequestService;
import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

record HiringRequestRequest(
        @NotBlank @Size(max = 120) String positionName,
        @Size(max = 1000) String description,
        @Size(max = HiringRequestService.MAX_SKILLS) List<@NotNull UUID> skillIds,
        @Size(max = MAX_CUSTOM_SKILLS) List<
                @NotBlank
                @Size(max = MAX_CUSTOM_SKILL_LENGTH)
                @Pattern(regexp = CONTAINS_LETTER_OR_DIGIT, message = "must contain a letter or a digit") String> customSkills,
        WorkMode workMode,
        Long cityId,
        Integer radiusKm,
        EducationLevel minEducationLevel,
        @Size(max = MAX_FIELDS_OF_STUDY) List<
                @NotNull @Pattern(regexp = ISCED_FIELD_CODE, message = "must be a four-digit ISCED-F code") String> fieldOfStudyCodes,
        ExperienceRange minExperience,
        Long version) {

    static final int MAX_CUSTOM_SKILLS = 10;
    static final int MAX_CUSTOM_SKILL_LENGTH = 100;
    static final int MAX_FIELDS_OF_STUDY = 10;
    static final String CONTAINS_LETTER_OR_DIGIT = "(?s).*[\\p{L}\\p{N}].*";
    static final String ISCED_FIELD_CODE = "[0-9]{4}";

    HiringRequestRequest {
        positionName = strippedOrNullIfBlank(positionName);
        description = strippedOrNullIfBlank(description);
        skillIds = skillIds == null ? List.of() : skillIds;
        customSkills = customSkills == null ? List.of() : customSkills;
        fieldOfStudyCodes = fieldOfStudyCodes == null ? List.of() : fieldOfStudyCodes;
    }

    HiringRequestChange toChange() {
        return new HiringRequestChange(
                positionName,
                description,
                new LinkedHashSet<>(withoutNulls(skillIds)),
                withoutNulls(customSkills).stream().map(String::strip).distinct().toList(),
                workMode,
                cityId,
                radiusKm,
                minEducationLevel,
                new LinkedHashSet<>(withoutNulls(fieldOfStudyCodes)),
                minExperience);
    }

    private static <T> List<T> withoutNulls(List<T> values) {
        return values.stream().filter(Objects::nonNull).toList();
    }

    private static String strippedOrNullIfBlank(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
