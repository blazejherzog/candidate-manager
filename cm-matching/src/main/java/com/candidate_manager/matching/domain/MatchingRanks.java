package com.candidate_manager.matching.domain;

import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;

public final class MatchingRanks {

    private MatchingRanks() {
    }

    public static Integer educationRank(EducationLevel level) {
        return level == null ? null : level.ordinal() + 1;
    }

    public static Integer experienceRank(ExperienceRange experience) {
        return experience == null ? null : experience.ordinal();
    }

    public static EducationLevel educationLevelOf(Integer rank) {
        return rank == null ? null : EducationLevel.values()[rank - 1];
    }

    public static ExperienceRange experienceOf(Integer rank) {
        return rank == null ? null : ExperienceRange.values()[rank];
    }
}
