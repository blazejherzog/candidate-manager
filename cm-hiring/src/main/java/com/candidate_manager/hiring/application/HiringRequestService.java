package com.candidate_manager.hiring.application;

import com.candidate_manager.hiring.domain.HiringRequest;
import com.candidate_manager.hiring.domain.HiringRequestContent;
import com.candidate_manager.hiring.domain.HiringRequestRepository;
import com.candidate_manager.hiring.domain.HiringRequestState;
import com.candidate_manager.hiring.domain.HiringRequestStatus;
import com.candidate_manager.shared.config.messaging.publisher.EventPublisher;
import com.candidate_manager.shared.directory.CatalogCity;
import com.candidate_manager.shared.directory.CatalogDirectory;
import com.candidate_manager.shared.directory.CatalogSkill;
import com.candidate_manager.shared.directory.EmployerCard;
import com.candidate_manager.shared.directory.EmployerDirectory;
import com.candidate_manager.shared.directory.MatchPreviewDirectory;
import com.candidate_manager.shared.event.HiringRequestClosedEvent;
import com.candidate_manager.shared.event.HiringRequestCriteria;
import com.candidate_manager.shared.event.HiringRequestPublishedEvent;
import com.candidate_manager.shared.profile.WorkMode;
import com.candidate_manager.shared.web.InvalidFieldsException;
import com.candidate_manager.shared.web.InvalidFieldsException.FieldError;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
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
public class HiringRequestService {

    public static final int MAX_SKILLS = 20;
    public static final Set<Integer> RADIUS_OPTIONS_KM = Set.of(10, 25, 50, 100, 200);
    private static final Sort NEWEST_CHANGE_FIRST = Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id"));

    private final HiringRequestRepository hiringRequestRepository;
    private final HiringRequestMapper hiringRequestMapper;
    private final CatalogDirectory catalogDirectory;
    private final EmployerDirectory employerDirectory;
    private final Clock businessClock;
    private final EventPublisher eventPublisher;
    private final MatchPreviewDirectory matchPreviewDirectory;

    @Transactional
    public HiringRequestDetails createDraft(UUID recruiterUserId, HiringRequestChange change) {
        HiringRequest request = hiringRequestRepository.saveAndFlush(
                new HiringRequest(recruiterUserId, validatedContent(change), Instant.now()));
        log.info("Created hiring request draft {} of recruiter {}", request.getId(), recruiterUserId);
        return hiringRequestMapper.toDetails(request, today());
    }

    @Transactional(readOnly = true)
    public HiringRequestDetails find(UUID recruiterUserId, UUID hiringRequestId) {
        return hiringRequestMapper.toDetails(findOwned(recruiterUserId, hiringRequestId), today());
    }

    @Transactional(readOnly = true)
    public HiringRequestSummaryPage list(UUID recruiterUserId, HiringRequestState state, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, NEWEST_CHANGE_FIRST);
        LocalDate today = today();
        Page<HiringRequest> requests = state == null
                ? hiringRequestRepository.findByRecruiterUserId(recruiterUserId, pageable)
                : switch (state) {
                    case DRAFT -> hiringRequestRepository.findByRecruiterUserIdAndStatus(
                            recruiterUserId, HiringRequestStatus.DRAFT, pageable);
                    case CLOSED -> hiringRequestRepository.findByRecruiterUserIdAndStatus(
                            recruiterUserId, HiringRequestStatus.CLOSED, pageable);
                    case OPEN -> hiringRequestRepository.findByRecruiterUserIdAndStatusAndOpenUntilGreaterThanEqual(
                            recruiterUserId, HiringRequestStatus.OPEN, today, pageable);
                    case EXPIRED -> hiringRequestRepository.findByRecruiterUserIdAndStatusAndOpenUntilLessThan(
                            recruiterUserId, HiringRequestStatus.OPEN, today, pageable);
                };
        return new HiringRequestSummaryPage(hiringRequestMapper.toSummaries(requests.getContent(), today),
                page, size, requests.getTotalElements(), requests.getTotalPages());
    }

    @Transactional
    public HiringRequestDetails update(UUID recruiterUserId, UUID hiringRequestId, HiringRequestChange change,
                                       long expectedVersion) {
        HiringRequest request = findOwnedInVersion(recruiterUserId, hiringRequestId, expectedVersion);
        request.updateContent(validatedContent(change), Instant.now());
        return hiringRequestMapper.toDetails(hiringRequestRepository.saveAndFlush(request), today());
    }

    @Transactional
    public void delete(UUID recruiterUserId, UUID hiringRequestId, long expectedVersion) {
        HiringRequest request = findOwnedInVersion(recruiterUserId, hiringRequestId, expectedVersion);
        request.requireDraft("Only a draft can be deleted; close a published hiring request instead");
        hiringRequestRepository.delete(request);
        hiringRequestRepository.flush();
        log.info("Deleted hiring request draft {}", hiringRequestId);
    }

    @Transactional
    public HiringRequestDetails publish(UUID recruiterUserId, UUID hiringRequestId, long expectedVersion) {
        HiringRequest request = findOwnedInVersion(recruiterUserId, hiringRequestId, expectedVersion);
        request.requireDraft("The hiring request is already published");
        requireReadyToPublish(request, recruiterUserId);
        request.publish(today(), Instant.now());
        HiringRequest publishedRequest = hiringRequestRepository.saveAndFlush(request);
        eventPublisher.publish(new HiringRequestPublishedEvent(UUID.randomUUID(), Instant.now(), criteriaOf(publishedRequest)));
        HiringRequestDetails published = hiringRequestMapper.toDetails(publishedRequest, today());
        log.info("Published hiring request {} until {}", hiringRequestId, published.openUntil());
        return published;
    }

    @Transactional
    public HiringRequestDetails close(UUID recruiterUserId, UUID hiringRequestId, long expectedVersion) {
        HiringRequest request = findOwnedInVersion(recruiterUserId, hiringRequestId, expectedVersion);
        request.close(Instant.now());
        HiringRequest closedRequest = hiringRequestRepository.saveAndFlush(request);
        eventPublisher.publish(new HiringRequestClosedEvent(UUID.randomUUID(), Instant.now(), criteriaOf(closedRequest)));
        log.info("Closed hiring request {}", hiringRequestId);
        return hiringRequestMapper.toDetails(closedRequest, today());
    }

    @Transactional
    public HiringRequestDetails duplicate(UUID recruiterUserId, UUID hiringRequestId) {
        HiringRequest original = findOwned(recruiterUserId, hiringRequestId);
        HiringRequest copy = hiringRequestRepository.saveAndFlush(
                new HiringRequest(recruiterUserId, original.content(), Instant.now()));
        log.info("Duplicated hiring request {} as draft {}", hiringRequestId, copy.getId());
        return hiringRequestMapper.toDetails(copy, today());
    }

    @Transactional(readOnly = true)
    public MatchPreview previewMatches(UUID recruiterUserId, UUID hiringRequestId) {
        HiringRequest request = findOwned(recruiterUserId, hiringRequestId);
        request.requireDraft("Only a draft has a match preview; a published hiring request has its matches");
        return MatchPreviewMapper.toPreview(request, matchPreviewDirectory.countMatchingCandidates(criteriaOf(request)));
    }

    private HiringRequestCriteria criteriaOf(HiringRequest request) {
        Optional<CatalogCity> city = request.getWorkMode() == WorkMode.REMOTE
                ? Optional.empty()
                : Optional.ofNullable(request.getCityId()).flatMap(catalogDirectory::findCity);
        return new HiringRequestCriteria(
                request.getId(),
                request.getRecruiterUserId(),
                Set.copyOf(request.getSkillIds()),
                request.getWorkMode(),
                city.map(CatalogCity::latitude).orElse(null),
                city.map(CatalogCity::longitude).orElse(null),
                request.getWorkMode() == WorkMode.REMOTE ? null : request.getRadiusKm(),
                request.getMinEducationLevel(),
                Set.copyOf(request.getFieldOfStudyCodes()),
                request.getMinExperience(),
                request.getPublishedAt(),
                request.getOpenUntil(),
                request.getPositionName(),
                request.getDescription(),
                request.getWorkMode() == WorkMode.REMOTE ? null : request.getCityId());
    }

    private HiringRequest findOwned(UUID recruiterUserId, UUID hiringRequestId) {
        return hiringRequestRepository.findById(hiringRequestId)
                .filter(request -> request.isOwnedBy(recruiterUserId))
                .orElseThrow(HiringRequestNotFoundException::new);
    }

    private HiringRequest findOwnedInVersion(UUID recruiterUserId, UUID hiringRequestId, long expectedVersion) {
        HiringRequest request = findOwned(recruiterUserId, hiringRequestId);
        if (!request.hasVersion(expectedVersion)) {
            throw new ObjectOptimisticLockingFailureException(HiringRequest.class, hiringRequestId);
        }
        return request;
    }

    private void requireReadyToPublish(HiringRequest request, UUID recruiterUserId) {
        List<FieldError> missing = new ArrayList<>();
        if (request.getSkillIds().isEmpty()) {
            missing.add(new FieldError("skillIds", "add at least one skill before publishing"));
        }
        if (request.getWorkMode() == null) {
            missing.add(new FieldError("workMode", "choose a work mode before publishing"));
        } else if (request.getWorkMode() != WorkMode.REMOTE) {
            if (request.getCityId() == null) {
                missing.add(new FieldError("cityId", "choose a city before publishing"));
            }
            if (request.getRadiusKm() == null) {
                missing.add(new FieldError("radiusKm", "choose a radius before publishing"));
            }
        }
        Optional<EmployerCard> employer = employerDirectory.findEmployerOfRecruiter(recruiterUserId);
        if (employer.map(EmployerCard::companyName).isEmpty()) {
            missing.add(new FieldError("companyName", "fill in the company name in the employer profile before publishing"));
        } else if (!employer.get().canPublishHiringRequests()) {
            missing.add(new FieldError("employerVerification", "the company must be verified before publishing"));
        }
        if (!missing.isEmpty()) {
            throw new InvalidFieldsException(missing);
        }
    }

    private HiringRequestContent validatedContent(HiringRequestChange change) {
        List<FieldError> errors = new ArrayList<>();
        if (change.cityId() != null && catalogDirectory.findCity(change.cityId()).isEmpty()) {
            errors.add(new FieldError("cityId", "unknown city"));
        }
        if (change.radiusKm() != null && !RADIUS_OPTIONS_KM.contains(change.radiusKm())) {
            errors.add(new FieldError("radiusKm", "must be one of 10, 25, 50, 100 or 200"));
        }
        if (!change.fieldOfStudyCodes().isEmpty()) {
            if (change.minEducationLevel() == null) {
                errors.add(new FieldError("fieldOfStudyCodes", "requires minEducationLevel"));
            } else if (change.fieldOfStudyCodes().stream().anyMatch(code -> catalogDirectory.findFieldOfStudy(code).isEmpty())) {
                errors.add(new FieldError("fieldOfStudyCodes", "contains unknown fields of study"));
            }
        }
        Map<UUID, CatalogSkill> chosenSkills = catalogDirectory.findSkills(change.skillIds());
        if (chosenSkills.size() != change.skillIds().size()) {
            errors.add(new FieldError("skillIds", "contains unknown skills"));
        }
        Set<UUID> skillIds = new LinkedHashSet<>();
        change.skillIds().stream().map(chosenSkills::get).filter(Objects::nonNull).map(CatalogSkill::currentId).forEach(skillIds::add);
        change.customSkills().forEach(label -> skillIds.add(catalogDirectory.resolveCustomSkill(label).currentId()));
        if (skillIds.size() > MAX_SKILLS) {
            errors.add(new FieldError("customSkills", "at most %d skills in total".formatted(MAX_SKILLS)));
        }
        if (!errors.isEmpty()) {
            throw new InvalidFieldsException(errors);
        }
        return new HiringRequestContent(change.positionName(), change.description(), skillIds, change.workMode(),
                change.cityId(), change.radiusKm(), change.minEducationLevel(), change.fieldOfStudyCodes(),
                change.minExperience());
    }

    private LocalDate today() {
        return LocalDate.now(businessClock);
    }
}
