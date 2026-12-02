package com.candidate_manager.notification.web;

import com.candidate_manager.notification.application.EmailSettingsService;
import com.candidate_manager.notification.application.EmailSettingsService.EmailSettings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.UUID;

@RestController
@RequestMapping("/api/notifications/email-settings")
@RequiredArgsConstructor
public class EmailSettingsController {

    private final EmailSettingsService emailSettingsService;

    @GetMapping
    public EmailSettings find(Principal user) {
        return emailSettingsService.find(UUID.fromString(user.getName()));
    }

    @PutMapping
    public EmailSettings change(@Valid @RequestBody ChangeEmailSettingsRequest request, Principal user) {
        return emailSettingsService.change(UUID.fromString(user.getName()), request.enabled());
    }

    record ChangeEmailSettingsRequest(@NotNull Boolean enabled) {
    }
}
