package com.candidate_manager.meeting.application;

import com.candidate_manager.meeting.application.MeetingViews.SlotTime;
import com.candidate_manager.shared.integration.BusyPeriod;
import com.candidate_manager.shared.integration.WorkingHours;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FreeSlotFinderTest {

    private static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");
    private static final LocalDate FRIDAY = LocalDate.of(2026, 12, 4);
    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 7);
    private static final WorkingHours MORNINGS = new WorkingHours(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
            LocalTime.of(9, 0), LocalTime.of(11, 0), WARSAW);
    private static final Duration HALF_AN_HOUR = Duration.ofMinutes(30);

    @Test
    void offersEveryStepThatFitsBeforeEndOfWorkingDay() {
        List<SlotTime> slots = FreeSlotFinder.find(MORNINGS, List.of(), Duration.ofMinutes(45), HALF_AN_HOUR, FRIDAY, FRIDAY, 1);

        assertThat(slots).extracting(SlotTime::startsAt).containsExactly(at(FRIDAY, 9, 0), at(FRIDAY, 9, 30), at(FRIDAY, 10, 0));
        assertThat(slots.getLast().endsAt()).isEqualTo(at(FRIDAY, 10, 45));
    }

    @Test
    void skipsSlotsOverlappingBusyPeriodsButKeepsAdjacentOnes() {
        List<BusyPeriod> busy = List.of(new BusyPeriod(at(FRIDAY, 9, 30), at(FRIDAY, 10, 0), null));

        List<SlotTime> slots = FreeSlotFinder.find(MORNINGS, busy, HALF_AN_HOUR, HALF_AN_HOUR, FRIDAY, FRIDAY, 1);

        assertThat(slots).extracting(SlotTime::startsAt).containsExactly(at(FRIDAY, 9, 0), at(FRIDAY, 10, 0), at(FRIDAY, 10, 30));
    }

    @Test
    void countsOnlyWorkingDaysAndStopsAtTheLimit() {
        List<SlotTime> slots = FreeSlotFinder.find(MORNINGS, List.of(), Duration.ofHours(2), HALF_AN_HOUR, FRIDAY, MONDAY.plusDays(7), 2);

        assertThat(slots).extracting(SlotTime::startsAt).containsExactly(at(FRIDAY, 9, 0), at(MONDAY, 9, 0));
    }

    @Test
    void usesTheTimeZoneOfWorkingHours() {
        WorkingHours london = new WorkingHours(EnumSet.of(DayOfWeek.FRIDAY), LocalTime.of(9, 0), LocalTime.of(9, 30), ZoneId.of("Europe/London"));

        List<SlotTime> slots = FreeSlotFinder.find(london, List.of(), HALF_AN_HOUR, HALF_AN_HOUR, FRIDAY, FRIDAY, 1);

        assertThat(slots).extracting(SlotTime::startsAt).containsExactly(at(FRIDAY, 10, 0));
    }

    private static Instant at(LocalDate day, int hour, int minute) {
        return day.atTime(hour, minute).atZone(WARSAW).toInstant();
    }
}
