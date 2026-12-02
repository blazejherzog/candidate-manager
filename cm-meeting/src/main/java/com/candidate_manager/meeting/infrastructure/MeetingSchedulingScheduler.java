package com.candidate_manager.meeting.infrastructure;

import com.candidate_manager.meeting.application.MeetingSchedulingService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "meeting.scheduling.enabled", havingValue = "true", matchIfMissing = true)
class MeetingSchedulingScheduler {

    private final MeetingSchedulingService meetingSchedulingService;

    @Scheduled(fixedDelayString = "${meeting.scheduling.fixed-delay}")
    void run() {
        meetingSchedulingService.scheduleChosenSlots();
    }
}
