package com.candidate_manager.hiring.application;

import com.candidate_manager.hiring.application.MatchPreview.MatchPreviewStage;
import com.candidate_manager.hiring.domain.HiringRequest;
import com.candidate_manager.shared.directory.MatchPreviewCounts;
import com.candidate_manager.shared.profile.WorkMode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class MatchPreviewMapper {

    static final int SMALLEST_SHOWN_COUNT = 5;

    private MatchPreviewMapper() {
    }

    static MatchPreview toPreview(HiringRequest request, MatchPreviewCounts counts) {
        if (request.getSkillIds().isEmpty()) {
            return new MatchPreview(false, locationSet(request), List.of(), null, null);
        }
        Map<MatchPreviewCriterion, Integer> exactCounts = new LinkedHashMap<>();
        exactCounts.put(MatchPreviewCriterion.SKILLS, counts.withSkills());
        boolean locationSet = locationSet(request);
        if (locationSet) {
            exactCounts.put(MatchPreviewCriterion.LOCATION, counts.withLocation());
            if (request.getMinEducationLevel() != null || !request.getFieldOfStudyCodes().isEmpty()) {
                exactCounts.put(MatchPreviewCriterion.EDUCATION, counts.withEducation());
            }
            if (request.getMinExperience() != null) {
                exactCounts.put(MatchPreviewCriterion.EXPERIENCE, counts.withExperience());
            }
        }
        List<MatchPreviewStage> stages = new ArrayList<>();
        exactCounts.forEach((criterion, count) -> stages.add(stageOf(criterion, count)));
        return new MatchPreview(true, locationSet, stages, stages.getLast(), biggestDropOf(exactCounts));
    }

    private static boolean locationSet(HiringRequest request) {
        return request.getWorkMode() == WorkMode.REMOTE
                || (request.getWorkMode() != null && request.getCityId() != null && request.getRadiusKm() != null);
    }

    private static MatchPreviewStage stageOf(MatchPreviewCriterion criterion, int count) {
        boolean hidden = count > 0 && count < SMALLEST_SHOWN_COUNT;
        return new MatchPreviewStage(criterion, hidden ? null : count, hidden);
    }

    private static MatchPreviewCriterion biggestDropOf(Map<MatchPreviewCriterion, Integer> exactCounts) {
        MatchPreviewCriterion biggestDrop = null;
        int largestLoss = 0;
        Integer previous = null;
        for (Map.Entry<MatchPreviewCriterion, Integer> stage : exactCounts.entrySet()) {
            if (previous != null && previous - stage.getValue() > largestLoss) {
                largestLoss = previous - stage.getValue();
                biggestDrop = stage.getKey();
            }
            previous = stage.getValue();
        }
        return biggestDrop;
    }
}
