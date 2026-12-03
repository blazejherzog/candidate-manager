package com.candidate_manager.matching.application;

import com.candidate_manager.matching.infrastructure.MatchPreviewRepository;
import com.candidate_manager.shared.directory.MatchPreviewCounts;
import com.candidate_manager.shared.directory.MatchPreviewDirectory;
import com.candidate_manager.shared.event.HiringRequestCriteria;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class MatchPreviewService implements MatchPreviewDirectory {

    private final MatchPreviewRepository matchPreviewRepository;
    private final MatchingProperties matchingProperties;

    @Override
    @Transactional(readOnly = true)
    public MatchPreviewCounts countMatchingCandidates(HiringRequestCriteria criteria) {
        if (criteria.skillIds().isEmpty()) {
            return new MatchPreviewCounts(0, 0, 0, 0);
        }
        return matchPreviewRepository.countMatchingCandidates(criteria, matchingProperties.skillThresholdPercent());
    }
}
