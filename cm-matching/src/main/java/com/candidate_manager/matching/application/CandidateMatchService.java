package com.candidate_manager.matching.application;

import com.candidate_manager.matching.application.MatchViews.CandidateMatchDetails;
import com.candidate_manager.matching.application.MatchViews.CandidateMatchSummary;
import com.candidate_manager.matching.application.MatchViews.MatchCompany;
import com.candidate_manager.matching.application.MatchViews.MatchRecruiter;
import com.candidate_manager.matching.domain.Match;
import com.candidate_manager.matching.domain.MatchRepository;
import com.candidate_manager.matching.domain.MatchingRanks;
import com.candidate_manager.matching.infrastructure.MatchViewRepository;
import com.candidate_manager.matching.infrastructure.RequestSnapshot;
import com.candidate_manager.shared.config.messaging.publisher.EventPublisher;
import com.candidate_manager.shared.directory.CandidateDirectory;
import com.candidate_manager.shared.directory.EmployerCard;
import com.candidate_manager.shared.directory.EmployerDirectory;
import com.candidate_manager.shared.event.CandidateInterestedEvent;
import com.candidate_manager.shared.profile.WorkMode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CandidateMatchService {

    private final MatchRepository matchRepository;
    private final MatchViewRepository matchViewRepository;
    private final MatchViewMapper matchViewMapper;
    private final CandidateDirectory candidateDirectory;
    private final EmployerDirectory employerDirectory;
    private final EventPublisher eventPublisher;
    private final Clock businessClock;

    @Transactional(readOnly = true)
    public List<CandidateMatchSummary> list(UUID candidateUserId) {
        Optional<UUID> candidateId = candidateDirectory.findCandidateIdOfUser(candidateUserId);
        if (candidateId.isEmpty()) {
            return List.of();
        }
        List<Match> matches = matchRepository.findByCandidateIdOrderByCreatedAtDesc(candidateId.get());
        Map<UUID, RequestSnapshot> requests = matchViewRepository.findRequests(
                matches.stream().map(Match::getHiringRequestId).distinct().toList());
        LocalDate today = today();
        return matches.stream().map(match -> {
            RequestSnapshot request = requests.get(match.getHiringRequestId());
            return new CandidateMatchSummary(match.getId(), match.stateFor(request.isOpenOn(today)), request.positionName(),
                    companyOf(request).map(EmployerCard::companyName).orElse(null), match.getMatchedSkillCount(),
                    match.getRequiredSkillCount(), match.getCreatedAt(), match.getVersion());
        }).toList();
    }

    @Transactional(readOnly = true)
    public CandidateMatchDetails find(UUID candidateUserId, UUID matchId) {
        return toDetails(findOwned(candidateUserId, matchId));
    }

    @Transactional
    public CandidateMatchDetails answer(UUID candidateUserId, UUID matchId, boolean interested, long expectedVersion) {
        Match match = findOwned(candidateUserId, matchId);
        if (!match.hasVersion(expectedVersion)) {
            throw new ObjectOptimisticLockingFailureException(Match.class, matchId);
        }
        RequestSnapshot request = matchViewRepository.findRequest(match.getHiringRequestId()).orElseThrow();
        match.answerByCandidate(interested, request.isOpenOn(today()), Instant.now());
        Match answered = matchRepository.saveAndFlush(match);
        if (interested) {
            eventPublisher.publish(new CandidateInterestedEvent(UUID.randomUUID(), Instant.now(), matchId,
                    request.hiringRequestId(), request.recruiterUserId(), request.positionName(),
                    companyOf(request).map(EmployerCard::companyName).orElse(null)));
        }
        log.info("Candidate answered match {}: {}", matchId, answered.getStatus());
        return toDetails(answered);
    }

    private CandidateMatchDetails toDetails(Match match) {
        RequestSnapshot request = matchViewRepository.findRequest(match.getHiringRequestId()).orElseThrow();
        Set<UUID> candidateSkills = matchViewRepository.candidateSkills(match.getCandidateId());
        Optional<EmployerCard> company = companyOf(request);
        MatchRecruiter recruiter = match.revealsRecruiter()
                ? employerDirectory.findRecruiterContact(request.recruiterUserId())
                .map(contact -> new MatchRecruiter(contact.firstName(), contact.lastName(), contact.email(), contact.phoneNumber()))
                .orElse(null)
                : null;
        return new CandidateMatchDetails(
                match.getId(),
                match.stateFor(request.isOpenOn(today())),
                request.positionName(),
                request.description(),
                company.map(card -> new MatchCompany(card.companyName(), card.companyDescription(), card.website(),
                        matchViewMapper.cityNameOf(card.cityId()))).orElse(null),
                WorkMode.valueOf(request.workMode()),
                matchViewMapper.cityOf(request.cityId()),
                request.radiusKm(),
                MatchingRanks.educationLevelOf(request.minEducationRank()),
                matchViewMapper.fieldsOfStudyOf(request.fieldOfStudyCodes()),
                MatchingRanks.experienceOf(request.minExperienceRank()),
                matchViewMapper.skillsOf(matchViewRepository.requestSkills(request.hiringRequestId()), candidateSkills),
                request.openUntil(),
                recruiter,
                match.getCreatedAt(),
                match.getVersion());
    }

    private Match findOwned(UUID candidateUserId, UUID matchId) {
        Optional<UUID> candidateId = candidateDirectory.findCandidateIdOfUser(candidateUserId);
        return matchRepository.findById(matchId)
                .filter(match -> candidateId.map(match.getCandidateId()::equals).orElse(false))
                .orElseThrow(MatchNotFoundException::new);
    }

    private Optional<EmployerCard> companyOf(RequestSnapshot request) {
        return employerDirectory.findEmployerOfRecruiter(request.recruiterUserId());
    }

    private LocalDate today() {
        return LocalDate.now(businessClock);
    }
}
