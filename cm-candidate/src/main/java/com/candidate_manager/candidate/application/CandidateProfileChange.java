package com.candidate_manager.candidate.application;

import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public record CandidateProfileChange(
        String firstName,
        String lastName,
        String phoneNumber,
        Long cityId,
        boolean willingToRelocate,
        Set<WorkMode> workModes,
        Set<UUID> skillIds,
        List<String> customSkills,
        EducationLevel educationLevel,
        String fieldOfStudyCode,
        ExperienceRange experience) {

    @Override
    public String toString() {
        return "CandidateProfileChange[***]";
    }
}
