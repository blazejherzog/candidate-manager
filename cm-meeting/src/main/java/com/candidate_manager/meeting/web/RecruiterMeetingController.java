package com.candidate_manager.meeting.web;

import com.candidate_manager.meeting.application.MeetingViews.FreeSlots;
import com.candidate_manager.meeting.application.MeetingViews.MeetingProposalChange;
import com.candidate_manager.meeting.application.MeetingViews.MeetingView;
import com.candidate_manager.meeting.application.RecruiterMeetingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Validated
@RestController
@RequestMapping("/api/recruiter/matches/{matchId}/meeting")
@PreAuthorize("hasRole('RECRUITER')")
@RequiredArgsConstructor
public class RecruiterMeetingController {

    private final RecruiterMeetingService recruiterMeetingService;

    @GetMapping
    public MeetingView find(@PathVariable UUID matchId, Principal recruiter) {
        return recruiterMeetingService.find(userIdOf(recruiter), matchId);
    }

    @GetMapping("/free-slots")
    public FreeSlots freeSlots(@PathVariable UUID matchId, @RequestParam int durationMinutes, Principal recruiter) {
        return recruiterMeetingService.freeSlots(userIdOf(recruiter), matchId, durationMinutes);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MeetingView propose(@PathVariable UUID matchId, @Valid @RequestBody ProposeMeetingRequest request,
                               Principal recruiter) {
        return recruiterMeetingService.propose(userIdOf(recruiter), matchId,
                new MeetingProposalChange(request.durationMinutes(), request.slotStarts()));
    }

    @PutMapping
    public MeetingView replace(@PathVariable UUID matchId, @Valid @RequestBody ReplaceMeetingRequest request,
                               Principal recruiter) {
        return recruiterMeetingService.replace(userIdOf(recruiter), matchId,
                new MeetingProposalChange(request.durationMinutes(), request.slotStarts()), request.version());
    }

    @PostMapping("/cancellation")
    public MeetingView cancel(@PathVariable UUID matchId, @Valid @RequestBody MeetingReasonRequest request,
                              Principal recruiter) {
        return recruiterMeetingService.cancel(userIdOf(recruiter), matchId, request.reason(), request.version());
    }

    private static UUID userIdOf(Principal principal) {
        return UUID.fromString(principal.getName());
    }

    record ProposeMeetingRequest(@NotNull Integer durationMinutes,
                                 @NotEmpty @Size(max = RecruiterMeetingService.MAX_SLOTS) List<@NotNull Instant> slotStarts) {
    }

    record ReplaceMeetingRequest(@NotNull Integer durationMinutes,
                                 @NotEmpty @Size(max = RecruiterMeetingService.MAX_SLOTS) List<@NotNull Instant> slotStarts,
                                 @NotNull Long version) {
    }
}
