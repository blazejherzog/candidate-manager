package com.candidate_manager.shared.directory;

import com.candidate_manager.shared.event.HiringRequestCriteria;

public interface MatchPreviewDirectory {

    MatchPreviewCounts countMatchingCandidates(HiringRequestCriteria criteria);
}
