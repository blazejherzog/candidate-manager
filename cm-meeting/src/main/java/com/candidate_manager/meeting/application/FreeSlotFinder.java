package com.candidate_manager.meeting.application;

import com.candidate_manager.meeting.application.MeetingViews.SlotTime;
import com.candidate_manager.shared.integration.BusyPeriod;
import com.candidate_manager.shared.integration.WorkingHours;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

final class FreeSlotFinder {

    private FreeSlotFinder() {
    }

    static List<SlotTime> find(WorkingHours workingHours, List<BusyPeriod> busyPeriods, Duration duration, Duration step,
                               LocalDate firstDay, LocalDate lastDay, int workingDays) {
        List<SlotTime> freeSlots = new ArrayList<>();
        int searchedWorkingDays = 0;
        for (LocalDate day = firstDay; !day.isAfter(lastDay) && searchedWorkingDays < workingDays; day = day.plusDays(1)) {
            if (!workingHours.days().contains(day.getDayOfWeek())) {
                continue;
            }
            searchedWorkingDays++;
            Instant dayEnd = day.atTime(workingHours.end()).atZone(workingHours.zone()).toInstant();
            for (Instant start = day.atTime(workingHours.start()).atZone(workingHours.zone()).toInstant();
                 !start.plus(duration).isAfter(dayEnd);
                 start = start.plus(step)) {
                Instant end = start.plus(duration);
                Instant slotStart = start;
                if (busyPeriods.stream().noneMatch(busy -> busy.overlaps(slotStart, end))) {
                    freeSlots.add(new SlotTime(start, end));
                }
            }
        }
        return freeSlots;
    }
}
