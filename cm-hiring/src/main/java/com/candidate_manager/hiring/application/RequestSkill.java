package com.candidate_manager.hiring.application;

import java.util.UUID;

public record RequestSkill(UUID id, String label, boolean verified, boolean reviewPending) {
}
