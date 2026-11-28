package com.candidate_manager.catalog.application;

import java.util.UUID;

public record SkillSuggestion(UUID id, String label, String matchedAlias) {

    public static SkillSuggestion of(UUID id, String preferredLabel, String matchedLabel) {
        return new SkillSuggestion(id, preferredLabel, matchedLabel.equalsIgnoreCase(preferredLabel) ? null : matchedLabel);
    }
}
