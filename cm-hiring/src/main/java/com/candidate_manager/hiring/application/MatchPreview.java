package com.candidate_manager.hiring.application;

import java.util.List;

public record MatchPreview(
        boolean skillsSet,
        boolean locationSet,
        List<MatchPreviewStage> stages,
        MatchPreviewStage result,
        MatchPreviewCriterion biggestDrop) {

    public record MatchPreviewStage(MatchPreviewCriterion criterion, Integer candidates, boolean fewerThanFive) {
    }
}
