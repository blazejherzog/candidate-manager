package com.candidate_manager.candidate.application;

import com.candidate_manager.candidate.domain.Candidate;
import com.candidate_manager.shared.directory.CatalogCity;
import com.candidate_manager.shared.directory.CatalogDirectory;
import com.candidate_manager.shared.directory.CatalogSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Component
@RequiredArgsConstructor
class CandidateProfileMapper {

    private static final Collator POLISH_ORDER = Collator.getInstance(Locale.forLanguageTag("pl"));

    private final CatalogDirectory catalogDirectory;

    CandidateProfile toProfile(Candidate candidate) {
        return new CandidateProfile(
                candidate.getId(),
                candidate.getEmail(),
                candidate.getFirstName(),
                candidate.getLastName(),
                candidate.getPhoneNumber(),
                cityOf(candidate),
                candidate.isWillingToRelocate(),
                candidate.getWorkModes().stream().sorted().toList(),
                skillsOf(candidate),
                educationOf(candidate),
                candidate.getExperience(),
                candidate.isComplete(),
                candidate.getCreatedAt(),
                candidate.getUpdatedAt(),
                candidate.getVersion());
    }

    private ProfileCity cityOf(Candidate candidate) {
        if (candidate.getCityId() == null) {
            return null;
        }
        CatalogCity city = catalogDirectory.findCity(candidate.getCityId()).orElseThrow();
        return new ProfileCity(city.id(), city.name(), city.municipality(), city.county(), city.voivodeship());
    }

    private List<ProfileSkill> skillsOf(Candidate candidate) {
        return catalogDirectory.findSkills(candidate.getSkillIds()).values().stream()
                .sorted(Comparator.comparing(CatalogSkill::label, POLISH_ORDER))
                .map(skill -> new ProfileSkill(skill.id(), skill.label(), skill.verified(), skill.reviewPending()))
                .toList();
    }

    private ProfileEducation educationOf(Candidate candidate) {
        if (candidate.getEducationLevel() == null) {
            return null;
        }
        ProfileFieldOfStudy fieldOfStudy = candidate.getFieldOfStudyCode() == null ? null
                : catalogDirectory.findFieldOfStudy(candidate.getFieldOfStudyCode())
                .map(field -> new ProfileFieldOfStudy(field.code(), field.name()))
                .orElseThrow();
        return new ProfileEducation(candidate.getEducationLevel(), fieldOfStudy);
    }
}
