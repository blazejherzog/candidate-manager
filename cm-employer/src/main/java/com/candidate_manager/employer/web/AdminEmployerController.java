package com.candidate_manager.employer.web;

import com.candidate_manager.employer.application.AdminEmployerService;
import com.candidate_manager.employer.application.AdminEmployerViews.VerificationRequestDetails;
import com.candidate_manager.employer.application.AdminEmployerViews.VerificationRequestPage;
import com.candidate_manager.employer.domain.VerificationStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.UUID;

@Validated
@RestController
@RequestMapping("/api/admin/employers")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminEmployerController {

    private final AdminEmployerService adminEmployerService;

    @GetMapping
    public VerificationRequestPage list(@RequestParam(defaultValue = "PENDING") VerificationStatus status,
                                        @RequestParam(defaultValue = "0") @Min(0) int page,
                                        @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return adminEmployerService.list(status, page, size);
    }

    @GetMapping("/{employerId}")
    public VerificationRequestDetails find(@PathVariable UUID employerId) {
        return adminEmployerService.find(employerId);
    }

    @PostMapping("/{employerId}/approve")
    public VerificationRequestDetails approve(@PathVariable UUID employerId, @Valid @RequestBody ApproveEmployerRequest request,
                                              Principal administrator) {
        return adminEmployerService.approve(userIdOf(administrator), employerId, request.version());
    }

    @PostMapping("/{employerId}/reject")
    public VerificationRequestDetails reject(@PathVariable UUID employerId, @Valid @RequestBody RejectEmployerRequest request,
                                             Principal administrator) {
        return adminEmployerService.reject(userIdOf(administrator), employerId, request.reason().strip(), request.version());
    }

    private static UUID userIdOf(Principal principal) {
        return UUID.fromString(principal.getName());
    }

    record ApproveEmployerRequest(@NotNull Long version) {
    }

    record RejectEmployerRequest(@NotBlank @Size(max = 500) String reason, @NotNull Long version) {
    }
}
