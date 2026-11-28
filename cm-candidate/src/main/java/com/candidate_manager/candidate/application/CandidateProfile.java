package com.candidate_manager.candidate.application;

import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CandidateProfile(
        UUID id,
        String email,
        String firstName,
        String lastName,
        String phoneNumber,
        ProfileCity city,
        boolean willingToRelocate,
        List<WorkMode> workModes,
        List<ProfileSkill> skills,
        ProfileEducation education,
        ExperienceRange experience,
        boolean complete,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    @Override
    public String toString() {
        return "CandidateProfile[id=%s, version=%d]".formatted(id, version);
    }
}
