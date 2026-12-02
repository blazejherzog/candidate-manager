package com.candidate_manager.employer;

import com.candidate_manager.employer.application.AdminEmployerService;
import com.candidate_manager.employer.application.EmployerProfile;
import com.candidate_manager.employer.application.EmployerProfileService;
import com.candidate_manager.employer.domain.EmployerDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.test.context.TestComponent;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

@TestComponent
@RequiredArgsConstructor
public class EmployerTestData {

    private static final int[] NIP_WEIGHTS = {6, 5, 7, 2, 3, 4, 5, 6, 7};

    private final EmployerProfileService employerProfileService;
    private final AdminEmployerService adminEmployerService;

    public UUID verifiedRecruiter(String companyName) {
        UUID userId = UUID.randomUUID();
        employerProfileService.createProfile(userId, userId + "@example.com", "Ewa", "Zielińska");
        EmployerProfile profile = employerProfileService.updateProfile(userId,
                new EmployerDetails("Ewa", "Zielińska", null, companyName, null, null, null, randomNip()), 0);
        EmployerProfile pending = employerProfileService.requestVerification(userId, profile.version());
        adminEmployerService.approve(UUID.randomUUID(), pending.id(), pending.version());
        return userId;
    }

    public static String randomNip() {
        while (true) {
            int[] digits = new int[10];
            int sum = 0;
            for (int index = 0; index < NIP_WEIGHTS.length; index++) {
                digits[index] = index == 0 ? 1 + ThreadLocalRandom.current().nextInt(9) : ThreadLocalRandom.current().nextInt(10);
                sum += NIP_WEIGHTS[index] * digits[index];
            }
            int checkDigit = sum % 11;
            if (checkDigit == 10) {
                continue;
            }
            digits[9] = checkDigit;
            StringBuilder nip = new StringBuilder();
            for (int digit : digits) {
                nip.append(digit);
            }
            return nip.toString();
        }
    }
}
