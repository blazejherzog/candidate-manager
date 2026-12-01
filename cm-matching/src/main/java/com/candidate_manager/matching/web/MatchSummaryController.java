package com.candidate_manager.matching.web;

import com.candidate_manager.matching.application.MatchSummary;
import com.candidate_manager.matching.application.MatchSummaryService;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/matching/hiring-requests")
@PreAuthorize("hasRole('RECRUITER')")
@RequiredArgsConstructor
public class MatchSummaryController {

    static final int MAX_HIRING_REQUESTS = 100;

    private final MatchSummaryService matchSummaryService;

    @GetMapping("/summary")
    public List<MatchSummary> summarize(@RequestParam @NotEmpty @Size(max = MAX_HIRING_REQUESTS) List<UUID> hiringRequestIds,
                                        Principal recruiter) {
        return matchSummaryService.summarize(UUID.fromString(recruiter.getName()), new LinkedHashSet<>(hiringRequestIds));
    }
}
