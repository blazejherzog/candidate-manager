package com.candidate_manager.integration.calendar;

import com.candidate_manager.integration.calendar.CalendarConnectionRepository.StoredConnection;
import com.candidate_manager.integration.calendar.MicrosoftIdentityClient.MicrosoftTokens;
import com.candidate_manager.shared.integration.CalendarReconnectRequiredException;
import com.candidate_manager.shared.integration.CalendarStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CalendarConnectionService {

    private static final int STATE_BYTES = 32;
    private static final int CODE_VERIFIER_BYTES = 64;

    private final MicrosoftProperties properties;
    private final MicrosoftIdentityClient identityClient;
    private final MicrosoftGraphClient graphClient;
    private final CalendarConnectionRepository connectionRepository;
    private final CalendarAuthorizationRepository authorizationRepository;
    private final TokenCipher tokenCipher;
    private final SecureRandom secureRandom = new SecureRandom();

    public CalendarConnectionView status(UUID recruiterUserId) {
        if (!properties.isConfigured()) {
            return new CalendarConnectionView(CalendarStatus.NOT_CONFIGURED, null);
        }
        return connectionRepository.find(recruiterUserId)
                .map(connection -> new CalendarConnectionView(connection.status(), connection.accountEmail()))
                .orElse(new CalendarConnectionView(CalendarStatus.NOT_CONNECTED, null));
    }

    public CalendarAuthorizationView startAuthorization(UUID recruiterUserId) {
        requireConfigured();
        Instant now = Instant.now();
        authorizationRepository.deleteExpired(now);
        String state = randomUrlSafe(STATE_BYTES);
        String codeVerifier = randomUrlSafe(CODE_VERIFIER_BYTES);
        authorizationRepository.save(state, recruiterUserId, codeVerifier, now.plus(properties.authorizationTtl()));
        URI authorizationUrl = identityClient.authorizationUrl(state, codeChallengeOf(codeVerifier));
        return new CalendarAuthorizationView(authorizationUrl);
    }

    public CalendarConnectionView connect(UUID recruiterUserId, String code, String state) {
        requireConfigured();
        String codeVerifier = authorizationRepository.consume(state, recruiterUserId, Instant.now())
                .orElseThrow(CalendarConnectionFailedException::new);
        MicrosoftTokens tokens = identityClient.redeemCode(code, codeVerifier);
        if (tokens.refreshToken() == null) {
            throw new CalendarConnectionFailedException();
        }
        String accountEmail = graphClient.accountEmail(tokens.accessToken());
        connectionRepository.saveConnected(recruiterUserId, accountEmail, tokenCipher.encrypt(tokens.refreshToken()), Instant.now());
        log.info("Connected Microsoft calendar of recruiter {}", recruiterUserId);
        return new CalendarConnectionView(CalendarStatus.CONNECTED, accountEmail);
    }

    public void disconnect(UUID recruiterUserId) {
        connectionRepository.delete(recruiterUserId);
        log.info("Disconnected calendar of recruiter {}", recruiterUserId);
    }

    String accessTokenFor(UUID recruiterUserId) {
        StoredConnection connection = connectionRepository.find(recruiterUserId)
                .filter(stored -> stored.status() == CalendarStatus.CONNECTED)
                .orElseThrow(() -> new CalendarReconnectRequiredException(
                        "The recruiter has no working calendar connection"));
        try {
            MicrosoftTokens tokens = identityClient.refresh(tokenCipher.decrypt(connection.encryptedRefreshToken()));
            if (tokens.refreshToken() != null) {
                connectionRepository.replaceRefreshToken(recruiterUserId, connection.encryptedRefreshToken(),
                        tokenCipher.encrypt(tokens.refreshToken()), Instant.now());
            }
            return tokens.accessToken();
        } catch (CalendarReconnectRequiredException rejected) {
            connectionRepository.markReconnectRequired(recruiterUserId, connection.encryptedRefreshToken(), Instant.now());
            log.warn("Calendar of recruiter {} needs to be connected again", recruiterUserId);
            throw rejected;
        }
    }

    private void requireConfigured() {
        if (!properties.isConfigured()) {
            throw new CalendarNotConfiguredException();
        }
    }

    private String randomUrlSafe(int bytes) {
        byte[] random = new byte[bytes];
        secureRandom.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    private static String codeChallengeOf(String codeVerifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException(missing);
        }
    }

    public record CalendarConnectionView(CalendarStatus status, String accountEmail) {
    }

    public record CalendarAuthorizationView(URI authorizationUrl) {
    }
}
