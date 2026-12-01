package com.candidate_manager.candidate.application;

import com.candidate_manager.candidate.domain.Candidate;
import com.candidate_manager.candidate.domain.CandidateDetails;
import com.candidate_manager.candidate.domain.CandidateRepository;
import com.candidate_manager.shared.config.messaging.publisher.EventPublisher;
import com.candidate_manager.shared.directory.CatalogCity;
import com.candidate_manager.shared.directory.CatalogDirectory;
import com.candidate_manager.shared.event.CandidateProfileChangedEvent;
import com.candidate_manager.shared.directory.CatalogSkill;
import com.candidate_manager.shared.profile.WorkMode;
import com.candidate_manager.shared.web.InvalidFieldsException;
import com.candidate_manager.shared.web.InvalidFieldsException.FieldError;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CandidateProfileService {

    public static final int MAX_SKILLS = 50;

    private final CandidateRepository candidateRepository;
    private final CatalogDirectory catalogDirectory;
    private final CandidateProfileMapper candidateProfileMapper;
    private final EventPublisher eventPublisher;

    @Transactional
    public void createProfile(UUID userId, String email, String firstName, String lastName) {
        Candidate candidate = candidateRepository.save(new Candidate(userId, email, firstName, lastName));
        log.info("Created candidate profile {} for user {}", candidate.getId(), userId);
    }

    @Transactional(readOnly = true)
    public CandidateProfile findProfile(UUID userId) {
        return candidateProfileMapper.toProfile(findCandidate(userId));
    }

    @Transactional
    public CandidateProfile updateProfile(UUID userId, CandidateProfileChange change, long expectedVersion) {
        Candidate candidate = findCandidate(userId);
        if (!candidate.hasVersion(expectedVersion)) {
            throw new ObjectOptimisticLockingFailureException(Candidate.class, candidate.getId());
        }
        candidate.updateDetails(validatedDetails(change), Instant.now());
        Candidate savedCandidate = candidateRepository.saveAndFlush(candidate);
        eventPublisher.publish(profileChangedEventOf(savedCandidate));
        CandidateProfile updatedProfile = candidateProfileMapper.toProfile(savedCandidate);
        log.info("Updated candidate profile {} to version {}", updatedProfile.id(), updatedProfile.version());
        return updatedProfile;
    }

    private CandidateDetails validatedDetails(CandidateProfileChange change) {
        List<FieldError> fieldErrors = new ArrayList<>();
        if (change.cityId() != null && catalogDirectory.findCity(change.cityId()).isEmpty()) {
            fieldErrors.add(fieldError("cityId", "unknown city"));
        }
        if (change.fieldOfStudyCode() != null) {
            if (change.educationLevel() == null) {
                fieldErrors.add(fieldError("fieldOfStudyCode", "requires educationLevel"));
            } else if (catalogDirectory.findFieldOfStudy(change.fieldOfStudyCode()).isEmpty()) {
                fieldErrors.add(fieldError("fieldOfStudyCode", "unknown field of study"));
            }
        }
        Map<UUID, CatalogSkill> chosenSkills = catalogDirectory.findSkills(change.skillIds());
        if (chosenSkills.size() != change.skillIds().size()) {
            fieldErrors.add(fieldError("skillIds", "contains unknown skills"));
        }
        Set<UUID> skillIds = new LinkedHashSet<>();
        change.skillIds().stream().map(chosenSkills::get).filter(Objects::nonNull).map(CatalogSkill::currentId).forEach(skillIds::add);
        change.customSkills().forEach(label -> skillIds.add(catalogDirectory.resolveCustomSkill(label).currentId()));
        if (skillIds.size() > MAX_SKILLS) {
            fieldErrors.add(fieldError("customSkills", "at most %d skills in total".formatted(MAX_SKILLS)));
        }
        if (!fieldErrors.isEmpty()) {
            throw new InvalidFieldsException(fieldErrors);
        }
        return new CandidateDetails(
                change.firstName(),
                change.lastName(),
                change.phoneNumber(),
                change.cityId(),
                change.willingToRelocate(),
                change.workModes().isEmpty() ? EnumSet.noneOf(WorkMode.class) : EnumSet.copyOf(change.workModes()),
                skillIds,
                change.educationLevel(),
                change.fieldOfStudyCode(),
                change.experience());
    }

    private CandidateProfileChangedEvent profileChangedEventOf(Candidate candidate) {
        Optional<CatalogCity> city = Optional.ofNullable(candidate.getCityId()).flatMap(catalogDirectory::findCity);
        return new CandidateProfileChangedEvent(
                UUID.randomUUID(),
                Instant.now(),
                candidate.getId(),
                candidate.getVersion(),
                candidate.isComplete(),
                city.map(CatalogCity::latitude).orElse(null),
                city.map(CatalogCity::longitude).orElse(null),
                candidate.isWillingToRelocate(),
                Set.copyOf(candidate.getWorkModes()),
                Set.copyOf(candidate.getSkillIds()),
                candidate.getEducationLevel(),
                candidate.getFieldOfStudyCode(),
                candidate.getExperience(),
                candidate.getUserId(),
                candidate.getCityId());
    }

    private Candidate findCandidate(UUID userId) {
        return candidateRepository.findByUserId(userId).orElseThrow(CandidateProfileNotFoundException::new);
    }

    private static FieldError fieldError(String field, String message) {
        return new FieldError(field, message);
    }
}
