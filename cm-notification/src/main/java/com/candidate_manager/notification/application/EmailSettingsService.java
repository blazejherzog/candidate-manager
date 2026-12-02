package com.candidate_manager.notification.application;

import com.candidate_manager.notification.infrastructure.EmailPreferenceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailSettingsService {

    private final EmailPreferenceRepository preferenceRepository;

    @Transactional(readOnly = true)
    public EmailSettings find(UUID userId) {
        return new EmailSettings(preferenceRepository.isEnabled(userId));
    }

    @Transactional
    public EmailSettings change(UUID userId, boolean enabled) {
        preferenceRepository.save(userId, enabled, Instant.now());
        log.info("User {} turned e-mail notifications {}", userId, enabled ? "on" : "off");
        return new EmailSettings(enabled);
    }

    public record EmailSettings(boolean enabled) {
    }
}
