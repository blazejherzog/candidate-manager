package com.candidate_manager.candidate.application;

import java.util.UUID;

public record ProfileSkill(UUID id, String label, boolean verified, boolean reviewPending) {
}
