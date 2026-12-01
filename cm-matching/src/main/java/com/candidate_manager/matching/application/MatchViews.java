package com.candidate_manager.matching.application;

import com.candidate_manager.matching.domain.MatchState;
import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class MatchViews {

    private MatchViews() {
    }

    public record MatchCity(long id, String name, String municipality, String county, String voivodeship) {
    }

    public record MatchSkill(UUID id, String label, boolean shared) {
    }

    public record MatchFieldOfStudy(String code, String name) {
    }

    public record MatchCompany(String name, String description, String website, String cityName) {
    }

    public record MatchRecruiter(String firstName, String lastName, String email, String phoneNumber) {

        @Override
        public String toString() {
            return "MatchRecruiter[***]";
        }
    }

    public record MatchCandidate(String firstName, String lastName, String email, String phoneNumber, MatchCity city,
                                 boolean willingToRelocate, List<WorkMode> workModes, List<MatchSkill> skills,
                                 EducationLevel educationLevel, MatchFieldOfStudy fieldOfStudy,
                                 ExperienceRange experience) {

        @Override
        public String toString() {
            return "MatchCandidate[***]";
        }
    }

    public record CandidateMatchSummary(UUID id, MatchState state, String positionName, String companyName,
                                        int matchedSkillCount, int requiredSkillCount, Instant createdAt, long version) {
    }

    public record CandidateMatchDetails(UUID id, MatchState state, String positionName, String description,
                                        MatchCompany company, WorkMode workMode, MatchCity city, Integer radiusKm,
                                        EducationLevel minEducationLevel, List<MatchFieldOfStudy> fieldsOfStudy,
                                        ExperienceRange minExperience, List<MatchSkill> skills, LocalDate openUntil,
                                        MatchRecruiter recruiter, Instant createdAt, long version) {
    }

    public record RecruiterMatchSummary(UUID id, MatchState state, int matchedSkillCount, int requiredSkillCount,
                                        String candidateName, Instant createdAt, long version) {
    }

    public record RecruiterMatchDetails(UUID id, UUID hiringRequestId, String positionName, MatchState state,
                                        int matchedSkillCount, int requiredSkillCount, MatchCandidate candidate,
                                        Instant createdAt, long version) {
    }
}
