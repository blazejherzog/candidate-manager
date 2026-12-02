package com.candidate_manager.shared.integration;

import java.time.Instant;
import java.util.UUID;

public record BusyPeriod(Instant start, Instant end, UUID meetingKey) {

    public boolean overlaps(Instant otherStart, Instant otherEnd) {
        return start.isBefore(otherEnd) && otherStart.isBefore(end);
    }
}
