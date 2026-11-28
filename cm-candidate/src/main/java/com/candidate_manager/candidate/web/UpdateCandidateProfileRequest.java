package com.candidate_manager.candidate.web;

import com.candidate_manager.candidate.application.CandidateProfileChange;
import com.candidate_manager.candidate.application.CandidateProfileService;
import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

record UpdateCandidateProfileRequest(
        @NotBlank @Size(max = 255) String firstName,
        @NotBlank @Size(max = 255) String lastName,
        @Pattern(regexp = E164_PHONE_NUMBER, message = "must be in E.164 format, e.g. +48123456789") String phoneNumber,
        Long cityId,
        boolean willingToRelocate,
        List<@NotNull WorkMode> workModes,
        @Size(max = CandidateProfileService.MAX_SKILLS) List<@NotNull UUID> skillIds,
        @Size(max = MAX_CUSTOM_SKILLS) List<
                @NotBlank
                @Size(max = MAX_CUSTOM_SKILL_LENGTH)
                @Pattern(regexp = CONTAINS_LETTER_OR_DIGIT, message = "must contain a letter or a digit") String> customSkills,
        EducationLevel educationLevel,
        @Pattern(regexp = ISCED_FIELD_CODE, message = "must be a four-digit ISCED-F code") String fieldOfStudyCode,
        ExperienceRange experience,
        @NotNull Long version) {

    static final String E164_PHONE_NUMBER = "\\+[1-9][0-9]{7,14}";
    static final int MAX_CUSTOM_SKILLS = 10;
    static final int MAX_CUSTOM_SKILL_LENGTH = 100;
    static final String CONTAINS_LETTER_OR_DIGIT = "(?s).*[\\p{L}\\p{N}].*";
    static final String ISCED_FIELD_CODE = "[0-9]{4}";

    UpdateCandidateProfileRequest {
        firstName = strippedOrNullIfBlank(firstName);
        lastName = strippedOrNullIfBlank(lastName);
        phoneNumber = strippedOrNullIfBlank(phoneNumber);
        fieldOfStudyCode = strippedOrNullIfBlank(fieldOfStudyCode);
        workModes = workModes == null ? List.of() : workModes;
        skillIds = skillIds == null ? List.of() : skillIds;
        customSkills = customSkills == null ? List.of() : customSkills;
    }

    CandidateProfileChange toChange() {
        return new CandidateProfileChange(
                firstName,
                lastName,
                phoneNumber,
                cityId,
                willingToRelocate,
                withoutNulls(workModes).isEmpty() ? EnumSet.noneOf(WorkMode.class) : EnumSet.copyOf(withoutNulls(workModes)),
                new LinkedHashSet<>(withoutNulls(skillIds)),
                withoutNulls(customSkills).stream().map(String::strip).distinct().toList(),
                educationLevel,
                fieldOfStudyCode,
                experience);
    }

    private static <T> List<T> withoutNulls(List<T> values) {
        return values.stream().filter(Objects::nonNull).toList();
    }

    private static String strippedOrNullIfBlank(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    @Override
    public String toString() {
        return "UpdateCandidateProfileRequest[version=%d]".formatted(version);
    }
}
