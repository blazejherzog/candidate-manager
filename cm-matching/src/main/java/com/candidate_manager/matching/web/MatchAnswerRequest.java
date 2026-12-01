package com.candidate_manager.matching.web;

import jakarta.validation.constraints.NotNull;

record MatchAnswerRequest(@NotNull Long version) {
}
