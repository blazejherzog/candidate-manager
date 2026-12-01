package com.candidate_manager.matching.application;

import com.candidate_manager.matching.infrastructure.CandidateMatchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MatchSummaryService {

    private final CandidateMatchRepository candidateMatchRepository;

    @Transactional(readOnly = true)
    public List<MatchSummary> summarize(UUID recruiterUserId, Collection<UUID> hiringRequestIds) {
        return candidateMatchRepository.countMatchesOfOwnedRequests(recruiterUserId, hiringRequestIds).entrySet().stream()
                .map(entry -> new MatchSummary(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparing(MatchSummary::hiringRequestId))
                .toList();
    }
}
