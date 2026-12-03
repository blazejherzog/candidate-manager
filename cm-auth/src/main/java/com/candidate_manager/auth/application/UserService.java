package com.candidate_manager.auth.application;

import com.candidate_manager.auth.domain.UserRole;
import com.candidate_manager.auth.infrastructure.KeycloakAdminClient;
import com.candidate_manager.auth.infrastructure.PendingRegistrationRepository;
import com.candidate_manager.shared.config.messaging.publisher.EventPublisher;
import com.candidate_manager.shared.config.messaging.event.DomainEvent;
import com.candidate_manager.shared.event.CandidateRegisteredEvent;
import com.candidate_manager.shared.event.RecruiterRegisteredEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final KeycloakAdminClient keycloakAdminClient;
    private final EventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final PendingRegistrationRepository pendingRegistrationRepository;
    private final IncompleteRegistrationCleanup incompleteRegistrationCleanup;
    private final RegistrationRateLimiter registrationRateLimiter;

    public void registerUser(RegisterUserCommand command, UserRole role, String clientAddress) {
        registrationRateLimiter.recordAttempt(clientAddress, command.email());
        UUID registrationId = UUID.randomUUID();
        pendingRegistrationRepository.insert(registrationId, Instant.now());
        String userId;
        try {
            userId = keycloakAdminClient.createUser(command, registrationId);
            keycloakAdminClient.assignRealmRole(userId, role);
            transactionTemplate.executeWithoutResult(transaction -> completeRegistration(registrationId, userId, command, role));
        } catch (UserAlreadyExistsException nothingWasCreated) {
            pendingRegistrationRepository.delete(registrationId);
            throw nothingWasCreated;
        } catch (RuntimeException registrationFailure) {
            incompleteRegistrationCleanup.cleanUpAfterFailure(registrationId);
            throw registrationFailure;
        }
        log.info("Registered user {} with role {}", userId, role);
    }

    private void completeRegistration(UUID registrationId, String userId, RegisterUserCommand command, UserRole role) {
        eventPublisher.publish(registeredEventOf(UUID.fromString(userId), command, role));
        if (!pendingRegistrationRepository.delete(registrationId)) {
            throw new RegistrationExpiredException();
        }
    }

    private static DomainEvent registeredEventOf(UUID userId, RegisterUserCommand command, UserRole role) {
        return switch (role) {
            case CANDIDATE -> new CandidateRegisteredEvent(
                    UUID.randomUUID(), Instant.now(), userId, command.email(), command.firstName(), command.lastName());
            case RECRUITER -> new RecruiterRegisteredEvent(
                    UUID.randomUUID(), Instant.now(), userId, command.email(), command.firstName(), command.lastName());
        };
    }
}
