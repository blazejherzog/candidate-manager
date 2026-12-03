package com.candidate_manager.auth.application;

import com.candidate_manager.auth.infrastructure.RegistrationAttemptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class RegistrationRateLimiter {

    private static final ChronoUnit WINDOW_UNIT = ChronoUnit.HOURS;
    private static final Duration WINDOW_RETENTION = Duration.ofDays(1);
    private static final Duration SHORTEST_RETRY_AFTER = Duration.ofSeconds(1);
    private static final String EMAIL_KEY_PREFIX = "email:";
    private static final String GLOBAL_KEY = "global";

    private final RegistrationAttemptRepository registrationAttemptRepository;
    private final RegistrationRateLimitProperties properties;
    private final Clock clock;

    public void recordAttempt(String clientAddress, String email) {
        recordAttempt(clientAddress, email, Instant.now(clock));
    }

    public void recordAttempt(String clientAddress, String email, Instant now) {
        Instant windowStart = now.truncatedTo(WINDOW_UNIT);
        List<RateLimit> limits = List.of(
                new RateLimit(ClientAddressLimitKey.of(clientAddress), properties.perClientAddress()),
                new RateLimit(EMAIL_KEY_PREFIX + hashOf(email), properties.perEmail()),
                new RateLimit(GLOBAL_KEY, properties.global()));
        for (RateLimit limit : limits) {
            if (registrationAttemptRepository.recordAttempt(limit.key(), windowStart) > limit.maxAttempts()) {
                throw new RegistrationRateLimitExceededException(retryAfter(now, windowStart));
            }
        }
    }

    public int deleteExpiredWindows() {
        return deleteExpiredWindows(Instant.now(clock));
    }

    public int deleteExpiredWindows(Instant now) {
        int deletedWindows = registrationAttemptRepository.deleteWindowsStartedBefore(now.minus(WINDOW_RETENTION));
        log.info("Registration rate limit cleanup deleted {} expired windows", deletedWindows);
        return deletedWindows;
    }

    private static Duration retryAfter(Instant now, Instant windowStart) {
        Duration untilWindowEnds = Duration.between(now, windowStart.plus(1, WINDOW_UNIT));
        Duration roundedUp = Duration.ofSeconds(untilWindowEnds.toSeconds() + (untilWindowEnds.toNanosPart() > 0 ? 1 : 0));
        return roundedUp.compareTo(SHORTEST_RETRY_AFTER) < 0 ? SHORTEST_RETRY_AFTER : roundedUp;
    }

    private static String hashOf(String email) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(email.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException missingAlgorithm) {
            throw new IllegalStateException(missingAlgorithm);
        }
    }

    private record RateLimit(String key, int maxAttempts) {
    }
}
