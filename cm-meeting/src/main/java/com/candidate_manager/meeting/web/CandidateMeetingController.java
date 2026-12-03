package com.candidate_manager.meeting.web;

import com.candidate_manager.meeting.application.CandidateMeetingService;
import com.candidate_manager.meeting.application.MeetingViews.MeetingView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.UUID;

@RestController
@RequestMapping("/api/candidate/matches/{matchId}/meeting")
@PreAuthorize("hasRole('CANDIDATE')")
@RequiredArgsConstructor
public class CandidateMeetingController {

    private final CandidateMeetingService candidateMeetingService;

    @GetMapping
    public MeetingView find(@PathVariable UUID matchId, Principal candidate) {
        return candidateMeetingService.find(userIdOf(candidate), matchId);
    }

    @PostMapping("/choice")
    public MeetingView choose(@PathVariable UUID matchId, @Valid @RequestBody ChooseMeetingSlotRequest request,
                              Principal candidate) {
        return candidateMeetingService.choose(userIdOf(candidate), matchId, request.slotId(), request.version());
    }

    @PostMapping("/cancellation")
    public MeetingView cancel(@PathVariable UUID matchId, @Valid @RequestBody MeetingReasonRequest request,
                              Principal candidate) {
        return candidateMeetingService.cancel(userIdOf(candidate), matchId, request.reason(), request.version());
    }

    @PostMapping("/reschedule-request")
    public MeetingView requestReschedule(@PathVariable UUID matchId, @Valid @RequestBody MeetingReasonRequest request,
                                         Principal candidate) {
        return candidateMeetingService.requestReschedule(userIdOf(candidate), matchId, request.reason(), request.version());
    }

    private static UUID userIdOf(Principal principal) {
        return UUID.fromString(principal.getName());
    }

    record ChooseMeetingSlotRequest(@NotNull UUID slotId, @NotNull Long version) {
    }
}
