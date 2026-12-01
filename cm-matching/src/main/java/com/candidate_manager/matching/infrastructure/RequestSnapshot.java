package com.candidate_manager.matching.infrastructure;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record RequestSnapshot(UUID hiringRequestId, UUID recruiterUserId, String positionName, String description,
                              String workMode, Long cityId, Integer radiusKm, Integer minEducationRank,
                              List<String> fieldOfStudyCodes, Integer minExperienceRank, LocalDate openUntil,
                              boolean closed) {

    public boolean isOpenOn(LocalDate today) {
        return !closed && !today.isAfter(openUntil);
    }
}
