package com.candidate_manager.matching.web;

import com.candidate_manager.matching.application.MatchViews.RecruiterMatchDetails;
import com.candidate_manager.matching.application.MatchViews.RecruiterMatchSummary;
import com.candidate_manager.matching.application.RecruiterMatchService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

@RestController
@PreAuthorize("hasRole('RECRUITER')")
@RequiredArgsConstructor
public class RecruiterMatchController {

    private final RecruiterMatchService recruiterMatchService;

    @GetMapping("/api/hiring-requests/{hiringRequestId}/matches")
    public List<RecruiterMatchSummary> listForRequest(@PathVariable UUID hiringRequestId, Principal recruiter) {
        return recruiterMatchService.listForRequest(userIdOf(recruiter), hiringRequestId);
    }

    @GetMapping("/api/recruiter/matches/{id}")
    public RecruiterMatchDetails find(@PathVariable UUID id, Principal recruiter) {
        return recruiterMatchService.find(userIdOf(recruiter), id);
    }

    @PostMapping("/api/recruiter/matches/{id}/confirm")
    public RecruiterMatchDetails confirm(@PathVariable UUID id, @Valid @RequestBody MatchAnswerRequest request,
                                         Principal recruiter) {
        return recruiterMatchService.answer(userIdOf(recruiter), id, true, request.version());
    }

    @PostMapping("/api/recruiter/matches/{id}/decline")
    public RecruiterMatchDetails decline(@PathVariable UUID id, @Valid @RequestBody MatchAnswerRequest request,
                                         Principal recruiter) {
        return recruiterMatchService.answer(userIdOf(recruiter), id, false, request.version());
    }

    private static UUID userIdOf(Principal principal) {
        return UUID.fromString(principal.getName());
    }
}
