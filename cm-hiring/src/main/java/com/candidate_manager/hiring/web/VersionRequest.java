package com.candidate_manager.hiring.web;

import jakarta.validation.constraints.NotNull;

record VersionRequest(@NotNull Long version) {
}
