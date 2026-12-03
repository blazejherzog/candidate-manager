package com.candidate_manager.meeting.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

record MeetingReasonRequest(@Size(max = MeetingReasonRequest.MAX_REASON_LENGTH) String reason, @NotNull Long version) {

    static final int MAX_REASON_LENGTH = 500;
}
