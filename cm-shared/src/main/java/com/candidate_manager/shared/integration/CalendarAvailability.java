package com.candidate_manager.shared.integration;

import java.util.List;
import java.util.Optional;

public record CalendarAvailability(List<BusyPeriod> busyPeriods, Optional<WorkingHours> workingHours) {
}
