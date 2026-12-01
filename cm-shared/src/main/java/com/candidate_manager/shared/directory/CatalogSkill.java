package com.candidate_manager.shared.directory;

import java.util.UUID;

public record CatalogSkill(UUID id, String label, boolean verified, boolean reviewPending, UUID mergedIntoSkillId) {

    public UUID currentId() {
        return mergedIntoSkillId == null ? id : mergedIntoSkillId;
    }
}
