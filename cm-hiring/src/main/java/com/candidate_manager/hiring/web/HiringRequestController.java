package com.candidate_manager.hiring.web;

import com.candidate_manager.hiring.application.HiringRequestDetails;
import com.candidate_manager.hiring.application.MatchPreview;
import com.candidate_manager.hiring.application.HiringRequestService;
import com.candidate_manager.hiring.application.HiringRequestSummaryPage;
import com.candidate_manager.hiring.domain.HiringRequestState;
import com.candidate_manager.shared.web.InvalidFieldsException;
import com.candidate_manager.shared.web.InvalidFieldsException.FieldError;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.security.Principal;
import java.util.List;
import java.util.UUID;

import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.HttpStatus.NO_CONTENT;

@RestController
@RequestMapping("/api/hiring-requests")
@PreAuthorize("hasRole('RECRUITER')")
@RequiredArgsConstructor
public class HiringRequestController {

    static final int MAX_PAGE_SIZE = 100;
    static final int MAX_PAGE_NUMBER = 10_000;

    private final HiringRequestService hiringRequestService;

    @PostMapping
    @ResponseStatus(CREATED)
    public ResponseEntity<HiringRequestDetails> createDraft(@Valid @RequestBody HiringRequestRequest request, Principal recruiter) {
        return created(hiringRequestService.createDraft(userIdOf(recruiter), request.toChange()));
    }

    @GetMapping
    public HiringRequestSummaryPage listOwn(@RequestParam(required = false) HiringRequestState state,
                                            @RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE_NUMBER) int page,
                                            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size,
                                            Principal recruiter) {
        return hiringRequestService.list(userIdOf(recruiter), state, page, size);
    }

    @GetMapping("/{id}/match-preview")
    public MatchPreview previewMatches(@PathVariable UUID id, Principal recruiter) {
        return hiringRequestService.previewMatches(userIdOf(recruiter), id);
    }

    @GetMapping("/{id}")
    public HiringRequestDetails find(@PathVariable UUID id, Principal recruiter) {
        return hiringRequestService.find(userIdOf(recruiter), id);
    }

    @PutMapping("/{id}")
    public HiringRequestDetails update(@PathVariable UUID id, @Valid @RequestBody HiringRequestRequest request,
                                       Principal recruiter) {
        if (request.version() == null) {
            throw new InvalidFieldsException(List.of(new FieldError("version", "must not be null")));
        }
        return hiringRequestService.update(userIdOf(recruiter), id, request.toChange(), request.version());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(NO_CONTENT)
    public void delete(@PathVariable UUID id, @RequestParam long version, Principal recruiter) {
        hiringRequestService.delete(userIdOf(recruiter), id, version);
    }

    @PostMapping("/{id}/publish")
    public HiringRequestDetails publish(@PathVariable UUID id, @Valid @RequestBody VersionRequest request, Principal recruiter) {
        return hiringRequestService.publish(userIdOf(recruiter), id, request.version());
    }

    @PostMapping("/{id}/close")
    public HiringRequestDetails close(@PathVariable UUID id, @Valid @RequestBody VersionRequest request, Principal recruiter) {
        return hiringRequestService.close(userIdOf(recruiter), id, request.version());
    }

    @PostMapping("/{id}/duplicate")
    @ResponseStatus(CREATED)
    public ResponseEntity<HiringRequestDetails> duplicate(@PathVariable UUID id, Principal recruiter) {
        return created(hiringRequestService.duplicate(userIdOf(recruiter), id));
    }

    private static ResponseEntity<HiringRequestDetails> created(HiringRequestDetails details) {
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/hiring-requests/{id}")
                .buildAndExpand(details.id())
                .toUri();
        return ResponseEntity.created(location).body(details);
    }

    private static UUID userIdOf(Principal principal) {
        return UUID.fromString(principal.getName());
    }
}
