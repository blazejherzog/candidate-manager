package com.candidate_manager.employer.web;

import com.candidate_manager.employer.application.EmployerProfile;
import com.candidate_manager.employer.application.EmployerProfileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.UUID;

@RestController
@RequestMapping("/api/employers/me")
@PreAuthorize("hasRole('RECRUITER')")
@RequiredArgsConstructor
public class EmployerProfileController {

    private final EmployerProfileService employerProfileService;

    @GetMapping
    public EmployerProfile findOwnProfile(Principal recruiter) {
        return employerProfileService.findProfile(userIdOf(recruiter));
    }

    @PutMapping
    public EmployerProfile updateOwnProfile(@Valid @RequestBody UpdateEmployerProfileRequest request, Principal recruiter) {
        return employerProfileService.updateProfile(userIdOf(recruiter), request.toDetails(), request.version());
    }

    @PostMapping("/verification")
    public EmployerProfile requestVerification(@Valid @RequestBody RequestVerificationRequest request, Principal recruiter) {
        return employerProfileService.requestVerification(userIdOf(recruiter), request.version());
    }

    private static UUID userIdOf(Principal principal) {
        return UUID.fromString(principal.getName());
    }

    record RequestVerificationRequest(@NotNull Long version) {
    }
}
