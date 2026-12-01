package com.candidate_manager.matching.application;

import com.candidate_manager.matching.infrastructure.CandidateMatchRepository;
import com.candidate_manager.matching.infrastructure.MatchingLock;
import com.candidate_manager.matching.infrastructure.MatchingProjectionRepository;
import com.candidate_manager.matching.infrastructure.MatchingProjectionRepository.MergedSkillOwners;
import com.candidate_manager.matching.infrastructure.NewMatch;
import com.candidate_manager.shared.config.messaging.publisher.EventPublisher;
import com.candidate_manager.shared.directory.EmployerCard;
import com.candidate_manager.shared.directory.EmployerDirectory;
import com.candidate_manager.shared.event.CandidateProfileChangedEvent;
import com.candidate_manager.shared.event.HiringRequestClosedEvent;
import com.candidate_manager.shared.event.HiringRequestPublishedEvent;
import com.candidate_manager.shared.event.MatchProposedEvent;
import com.candidate_manager.shared.event.SkillMergedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class MatchingService {

    private final MatchingLock matchingLock;
    private final MatchingProjectionRepository projectionRepository;
    private final CandidateMatchRepository candidateMatchRepository;
    private final MatchingProperties matchingProperties;
    private final Clock businessClock;
    private final EmployerDirectory employerDirectory;
    private final EventPublisher eventPublisher;

    @Transactional(propagation = Propagation.MANDATORY)
    public void onCandidateProfileChanged(CandidateProfileChangedEvent profile) {
        matchingLock.acquireForCurrentTransaction();
        if (!projectionRepository.saveCandidateIfNewer(profile, Instant.now())) {
            log.info("Ignored outdated version {} of candidate profile {}", profile.profileVersion(), profile.candidateId());
            return;
        }
        List<NewMatch> matches = candidateMatchRepository.matchRequestsToCandidate(profile.candidateId(),
                matchingProperties.skillThresholdPercent(), LocalDate.now(businessClock), Instant.now());
        announce(matches);
        log.info("Matched candidate {} to {} new hiring requests", profile.candidateId(), matches.size());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void onHiringRequestPublished(HiringRequestPublishedEvent event) {
        matchingLock.acquireForCurrentTransaction();
        if (!projectionRepository.savePublishedRequest(event.criteria())) {
            log.info("Hiring request {} is already known to matching", event.criteria().hiringRequestId());
            return;
        }
        List<NewMatch> matches = candidateMatchRepository.matchCandidatesToRequest(event.criteria().hiringRequestId(),
                matchingProperties.skillThresholdPercent(), LocalDate.now(businessClock), Instant.now());
        announce(matches);
        log.info("Matched hiring request {} to {} candidates", event.criteria().hiringRequestId(), matches.size());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void onSkillMerged(SkillMergedEvent event) {
        matchingLock.acquireForCurrentTransaction();
        MergedSkillOwners owners = projectionRepository.replaceMergedSkill(event.customSkillId(), event.catalogSkillId());
        LocalDate today = LocalDate.now(businessClock);
        int threshold = matchingProperties.skillThresholdPercent();
        List<NewMatch> matches = new ArrayList<>();
        owners.candidateIds().forEach(candidateId ->
                matches.addAll(candidateMatchRepository.matchRequestsToCandidate(candidateId, threshold, today, Instant.now())));
        owners.hiringRequestIds().forEach(hiringRequestId ->
                matches.addAll(candidateMatchRepository.matchCandidatesToRequest(hiringRequestId, threshold, today, Instant.now())));
        announce(matches);
        log.info("Merged skill {} into {}: {} candidates, {} hiring requests, {} new matches", event.customSkillId(),
                event.catalogSkillId(), owners.candidateIds().size(), owners.hiringRequestIds().size(), matches.size());
    }

    private void announce(List<NewMatch> matches) {
        Map<UUID, String> companyNames = new HashMap<>();
        for (NewMatch match : matches) {
            if (match.candidateUserId() == null) {
                log.warn("Match {} has no candidate user to notify", match.matchId());
                continue;
            }
            String companyName = companyNames.computeIfAbsent(match.recruiterUserId(), recruiterUserId ->
                    employerDirectory.findEmployerOfRecruiter(recruiterUserId).map(EmployerCard::companyName).orElse(null));
            eventPublisher.publish(new MatchProposedEvent(UUID.randomUUID(), Instant.now(), match.matchId(),
                    match.hiringRequestId(), match.candidateUserId(), match.positionName(), companyName));
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void onHiringRequestClosed(HiringRequestClosedEvent event) {
        matchingLock.acquireForCurrentTransaction();
        projectionRepository.saveClosedRequest(event.criteria());
        log.info("Hiring request {} closed for matching", event.criteria().hiringRequestId());
    }
}
