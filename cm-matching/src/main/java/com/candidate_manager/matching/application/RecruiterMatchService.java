package com.candidate_manager.matching.application;

import com.candidate_manager.matching.application.MatchViews.MatchCandidate;
import com.candidate_manager.matching.application.MatchViews.RecruiterMatchDetails;
import com.candidate_manager.matching.application.MatchViews.RecruiterMatchSummary;
import com.candidate_manager.matching.domain.Match;
import com.candidate_manager.matching.domain.MatchRepository;
import com.candidate_manager.matching.domain.MatchingRanks;
import com.candidate_manager.matching.infrastructure.CandidateSnapshot;
import com.candidate_manager.matching.infrastructure.MatchViewRepository;
import com.candidate_manager.matching.infrastructure.RequestSnapshot;
import com.candidate_manager.shared.config.messaging.publisher.EventPublisher;
import com.candidate_manager.shared.directory.CandidateContact;
import com.candidate_manager.shared.directory.CandidateDirectory;
import com.candidate_manager.shared.directory.EmployerCard;
import com.candidate_manager.shared.directory.EmployerDirectory;
import com.candidate_manager.shared.event.RecruiterRespondedEvent;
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
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecruiterMatchService {

    private final MatchRepository matchRepository;
    private final MatchViewRepository matchViewRepository;
    private final MatchViewMapper matchViewMapper;
    private final CandidateDirectory candidateDirectory;
    private final EmployerDirectory employerDirectory;
    private final EventPublisher eventPublisher;
    private final Clock businessClock;

    @Transactional(readOnly = true)
    public List<RecruiterMatchSummary> listForRequest(UUID recruiterUserId, UUID hiringRequestId) {
        RequestSnapshot request = matchViewRepository.findRequest(hiringRequestId)
                .filter(snapshot -> snapshot.recruiterUserId().equals(recruiterUserId))
                .orElseThrow(MatchNotFoundException::new);
        List<Match> matches = matchRepository.findByHiringRequestIdOrderByCreatedAt(hiringRequestId);
        Map<UUID, CandidateContact> contacts = candidateDirectory.findContactsByCandidateId(
                matches.stream().filter(Match::revealsCandidate).map(Match::getCandidateId).toList());
        boolean open = request.isOpenOn(today());
        return matches.stream().map(match -> new RecruiterMatchSummary(
                match.getId(),
                match.stateFor(open),
                match.getMatchedSkillCount(),
                match.getRequiredSkillCount(),
                match.revealsCandidate() && contacts.containsKey(match.getCandidateId())
                        ? contacts.get(match.getCandidateId()).firstName() + " " + contacts.get(match.getCandidateId()).lastName()
                        : null,
                match.getCreatedAt(),
                match.getVersion())).toList();
    }

    @Transactional(readOnly = true)
    public RecruiterMatchDetails find(UUID recruiterUserId, UUID matchId) {
        Match match = matchRepository.findById(matchId).orElseThrow(MatchNotFoundException::new);
        return toDetails(match, ownedRequestOf(match, recruiterUserId));
    }

    @Transactional
    public RecruiterMatchDetails answer(UUID recruiterUserId, UUID matchId, boolean confirmed, long expectedVersion) {
        Match match = matchRepository.findById(matchId).orElseThrow(MatchNotFoundException::new);
        RequestSnapshot request = ownedRequestOf(match, recruiterUserId);
        if (!match.hasVersion(expectedVersion)) {
            throw new ObjectOptimisticLockingFailureException(Match.class, matchId);
        }
        match.answerByRecruiter(confirmed, Instant.now());
        Match answered = matchRepository.saveAndFlush(match);
        CandidateSnapshot candidate = matchViewRepository.findCandidate(match.getCandidateId()).orElseThrow();
        eventPublisher.publish(new RecruiterRespondedEvent(UUID.randomUUID(), Instant.now(), matchId,
                request.hiringRequestId(), candidate.userId(), request.positionName(),
                employerDirectory.findEmployerOfRecruiter(recruiterUserId).map(EmployerCard::companyName).orElse(null),
                confirmed));
        log.info("Recruiter answered match {}: {}", matchId, answered.getStatus());
        return toDetails(answered, request);
    }

    private RequestSnapshot ownedRequestOf(Match match, UUID recruiterUserId) {
        return matchViewRepository.findRequest(match.getHiringRequestId())
                .filter(request -> request.recruiterUserId().equals(recruiterUserId))
                .orElseThrow(MatchNotFoundException::new);
    }

    private RecruiterMatchDetails toDetails(Match match, RequestSnapshot request) {
        return new RecruiterMatchDetails(
                match.getId(),
                request.hiringRequestId(),
                request.positionName(),
                match.stateFor(request.isOpenOn(today())),
                match.getMatchedSkillCount(),
                match.getRequiredSkillCount(),
                match.revealsCandidate() ? candidateOf(match, request) : null,
                match.getCreatedAt(),
                match.getVersion());
    }

    private MatchCandidate candidateOf(Match match, RequestSnapshot request) {
        CandidateSnapshot candidate = matchViewRepository.findCandidate(match.getCandidateId()).orElseThrow();
        CandidateContact contact = candidateDirectory.findContactsByCandidateId(List.of(match.getCandidateId()))
                .get(match.getCandidateId());
        Set<UUID> requestedSkills = matchViewRepository.requestSkills(request.hiringRequestId());
        return new MatchCandidate(
                contact.firstName(),
                contact.lastName(),
                contact.email(),
                contact.phoneNumber(),
                matchViewMapper.cityOf(candidate.cityId()),
                candidate.willingToRelocate(),
                candidate.workModes().stream().map(WorkMode::valueOf).sorted().toList(),
                matchViewMapper.skillsOf(matchViewRepository.candidateSkills(match.getCandidateId()), requestedSkills),
                MatchingRanks.educationLevelOf(candidate.educationRank()),
                matchViewMapper.fieldOfStudyOf(candidate.fieldOfStudyCode()),
                MatchingRanks.experienceOf(candidate.experienceRank()));
    }

    private LocalDate today() {
        return LocalDate.now(businessClock);
    }
}
