package com.candidate_manager.matching.web;

import com.candidate_manager.matching.application.CandidateMatchService;
import com.candidate_manager.matching.application.MatchViews.CandidateMatchDetails;
import com.candidate_manager.matching.application.MatchViews.CandidateMatchSummary;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/candidate/matches")
@PreAuthorize("hasRole('CANDIDATE')")
@RequiredArgsConstructor
public class CandidateMatchController {

    private final CandidateMatchService candidateMatchService;

    @GetMapping
    public List<CandidateMatchSummary> listOwn(Principal candidate) {
        return candidateMatchService.list(userIdOf(candidate));
    }

    @GetMapping("/{id}")
    public CandidateMatchDetails find(@PathVariable UUID id, Principal candidate) {
        return candidateMatchService.find(userIdOf(candidate), id);
    }

    @PostMapping("/{id}/interest")
    public CandidateMatchDetails expressInterest(@PathVariable UUID id, @Valid @RequestBody MatchAnswerRequest request,
                                                 Principal candidate) {
        return candidateMatchService.answer(userIdOf(candidate), id, true, request.version());
    }

    @PostMapping("/{id}/decline")
    public CandidateMatchDetails decline(@PathVariable UUID id, @Valid @RequestBody MatchAnswerRequest request,
                                         Principal candidate) {
        return candidateMatchService.answer(userIdOf(candidate), id, false, request.version());
    }

    private static UUID userIdOf(Principal principal) {
        return UUID.fromString(principal.getName());
    }
}
