package com.candidate_manager.web;

import com.candidate_manager.shared.config.messaging.operations.application.DeadLetterService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/admin/dead-letters")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminDeadLetterController {

    private final DeadLetterService deadLetterService;

    @GetMapping
    public List<DeadLetterQueueStatus> listDeadLetterQueues() {
        return deadLetterService.list().stream().map(DeadLetterQueueStatus::from).toList();
    }

    @PostMapping("/{queue}/redelivery")
    public RedeliveryResult redeliverDeadLetters(@PathVariable String queue, Principal administrator) {
        return RedeliveryResult.from(deadLetterService.redeliver(queue, administrator.getName()));
    }
}
