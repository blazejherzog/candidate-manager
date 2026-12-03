package com.candidate_manager.notification;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.notification.MailpitContainer.ReceivedMail;
import com.candidate_manager.notification.application.EmailNotificationService;
import com.candidate_manager.notification.application.NotificationService;
import com.candidate_manager.notification.domain.NotificationType;
import com.candidate_manager.notification.infrastructure.EmailDeliveryRepository;
import com.candidate_manager.shared.directory.UserAccount;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EmailNotificationIntegrationTest {

    private static final int MAX_ATTEMPTS = 5;
    private static final Duration PAST_COLLECT_WINDOW = Duration.ofMinutes(6);

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private EmailNotificationService emailNotificationService;

    @Autowired
    private EmailDeliveryRepository deliveryRepository;

    @Autowired
    private ScriptedUserAccountDirectory accounts;

    @Autowired
    private MailpitContainer mailpit;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void sendsOneEmailWithAllNotificationsCollectedWithinTheWindow() {
        UUID candidate = UUID.randomUUID();
        UUID firstMatch = notify(candidate, NotificationType.MATCH_PROPOSED, "Acme");
        UUID secondMatch = notify(candidate, NotificationType.MATCH_PROPOSED, "Globex");
        makeReady(candidate);

        emailNotificationService.sendPendingEmails();

        List<ReceivedMail> mails = mailpit.mailsTo(candidate + "@example.com");
        assertThat(mails).hasSize(1);
        ReceivedMail mail = mails.getFirst();
        assertThat(mail.subject()).isEqualTo("Masz 2 nowe powiadomienia w Candidate Manager");
        assertThat(mail.from()).isEqualTo("no-reply@candidate-manager.localhost");
        assertThat(mail.text()).contains("Dzień dobry, Ewa!", "Firma „Acme” jest zainteresowana", "Firma „Globex” jest zainteresowana",
                "http://localhost:5173/matches/" + firstMatch, "http://localhost:5173/matches/" + secondMatch,
                "http://localhost:5173/settings/email");
        assertThat(mail.html()).contains("href=\"http://localhost:5173/matches/" + firstMatch + "\"");
        assertThat(statusesOf(candidate)).containsOnly("SENT");
    }

    @Test
    void waitsUntilTheCollectWindowEndsAndSendsEachNotificationOnce() {
        UUID candidate = UUID.randomUUID();
        notify(candidate, NotificationType.MEETING_PROPOSED, "Acme");

        emailNotificationService.sendPendingEmails();
        assertThat(mailpit.mailsTo(candidate + "@example.com")).isEmpty();
        assertThat(statusesOf(candidate)).containsOnly("PENDING");

        makeReady(candidate);
        emailNotificationService.sendPendingEmails();
        emailNotificationService.sendPendingEmails();
        assertThat(mailpit.mailsTo(candidate + "@example.com")).hasSize(1)
                .first().extracting(ReceivedMail::subject)
                .isEqualTo("Firma „Acme” proponuje terminy rozmowy na stanowisko „Magazynier”. Wybierz jeden z nich.");
    }

    static Stream<Arguments> expectedTextsWithAndWithoutCompany() {
        return Stream.of(
                Arguments.of(NotificationType.MATCH_PROPOSED, "Acme", "Firma „Acme” jest zainteresowana Twoim profilem na stanowisko „Magazynier”."),
                Arguments.of(NotificationType.MATCH_PROPOSED, null, "Pracodawca jest zainteresowany Twoim profilem na stanowisko „Magazynier”."),
                Arguments.of(NotificationType.CANDIDATE_INTERESTED, "Acme", "Kandydat jest zainteresowany stanowiskiem „Magazynier”. Możesz zobaczyć jego dane."),
                Arguments.of(NotificationType.CANDIDATE_INTERESTED, null, "Kandydat jest zainteresowany stanowiskiem „Magazynier”. Możesz zobaczyć jego dane."),
                Arguments.of(NotificationType.RECRUITER_CONFIRMED, "Acme", "Firma „Acme” potwierdziła zainteresowanie Twoją kandydaturą na stanowisko „Magazynier”. Wkrótce zaproponuje termin rozmowy."),
                Arguments.of(NotificationType.RECRUITER_CONFIRMED, null, "Pracodawca potwierdził zainteresowanie Twoją kandydaturą na stanowisko „Magazynier”. Wkrótce zaproponuje termin rozmowy."),
                Arguments.of(NotificationType.RECRUITER_DECLINED, "Acme", "Firma „Acme” nie będzie kontynuować rekrutacji na stanowisko „Magazynier”. Dziękujemy za zainteresowanie."),
                Arguments.of(NotificationType.RECRUITER_DECLINED, null, "Pracodawca nie będzie kontynuować rekrutacji na stanowisko „Magazynier”. Dziękujemy za zainteresowanie."),
                Arguments.of(NotificationType.MEETING_PROPOSED, "Acme", "Firma „Acme” proponuje terminy rozmowy na stanowisko „Magazynier”. Wybierz jeden z nich."),
                Arguments.of(NotificationType.MEETING_PROPOSED, null, "Pracodawca proponuje terminy rozmowy na stanowisko „Magazynier”. Wybierz jeden z nich."),
                Arguments.of(NotificationType.MEETING_SCHEDULED, "Acme", "Rozmowa na stanowisko „Magazynier” jest umówiona."),
                Arguments.of(NotificationType.MEETING_SCHEDULED, null, "Rozmowa na stanowisko „Magazynier” jest umówiona."),
                Arguments.of(NotificationType.MEETING_SLOT_TAKEN, "Acme", "Wybrany termin rozmowy na stanowisko „Magazynier” jest już zajęty. Wybierz inny."),
                Arguments.of(NotificationType.MEETING_SLOT_TAKEN, null, "Wybrany termin rozmowy na stanowisko „Magazynier” jest już zajęty. Wybierz inny."),
                Arguments.of(NotificationType.MEETING_NEEDS_NEW_SLOTS, "Acme", "Terminy rozmowy na stanowisko „Magazynier” nie są już dostępne. Zaproponuj kandydatowi nowe."),
                Arguments.of(NotificationType.MEETING_NEEDS_NEW_SLOTS, null, "Terminy rozmowy na stanowisko „Magazynier” nie są już dostępne. Zaproponuj kandydatowi nowe."),
                Arguments.of(NotificationType.MEETING_RESCHEDULED, "Acme", "Firma „Acme” zmienia termin rozmowy na stanowisko „Magazynier”. Wybierz nowy termin."),
                Arguments.of(NotificationType.MEETING_RESCHEDULED, null, "Pracodawca zmienia termin rozmowy na stanowisko „Magazynier”. Wybierz nowy termin."),
                Arguments.of(NotificationType.MEETING_CANCELLED_BY_RECRUITER, "Acme", "Rozmowa na stanowisko „Magazynier” została odwołana przez pracodawcę."),
                Arguments.of(NotificationType.MEETING_CANCELLED_BY_RECRUITER, null, "Rozmowa na stanowisko „Magazynier” została odwołana przez pracodawcę."),
                Arguments.of(NotificationType.MEETING_CANCELLED_BY_CANDIDATE, "Acme", "Kandydat odwołał rozmowę na stanowisko „Magazynier”."),
                Arguments.of(NotificationType.MEETING_CANCELLED_BY_CANDIDATE, null, "Kandydat odwołał rozmowę na stanowisko „Magazynier”."),
                Arguments.of(NotificationType.MEETING_RESCHEDULE_REQUESTED, "Acme", "Kandydat prosi o inny termin rozmowy na stanowisko „Magazynier”. Zaproponuj nowe terminy."),
                Arguments.of(NotificationType.MEETING_RESCHEDULE_REQUESTED, null, "Kandydat prosi o inny termin rozmowy na stanowisko „Magazynier”. Zaproponuj nowe terminy."),
                Arguments.of(NotificationType.EMPLOYER_VERIFIED, "Acme", "Firma „Acme” została zweryfikowana. Możesz publikować zapotrzebowania."),
                Arguments.of(NotificationType.EMPLOYER_VERIFIED, null, "Twoja firma została zweryfikowana. Możesz publikować zapotrzebowania."),
                Arguments.of(NotificationType.EMPLOYER_REJECTED, "Acme", "Weryfikacja firmy „Acme” została odrzucona. Sprawdź powód w profilu firmy."),
                Arguments.of(NotificationType.EMPLOYER_REJECTED, null, "Weryfikacja Twojej firmy została odrzucona. Sprawdź powód w profilu firmy."));
    }

    @ParameterizedTest
    @MethodSource("expectedTextsWithAndWithoutCompany")
    void usesTheSameTextsAsTheInAppNotifications(NotificationType type, String companyName, String expectedText) {
        assertThat(subjectOfSingleEmail(type, companyName)).isEqualTo(expectedText);
    }

    @Test
    void treatsABlankCompanyNameAsUnknown() {
        assertThat(subjectOfSingleEmail(NotificationType.MATCH_PROPOSED, " "))
                .isEqualTo("Pracodawca jest zainteresowany Twoim profilem na stanowisko „Magazynier”.");
        assertThat(subjectOfSingleEmail(NotificationType.EMPLOYER_VERIFIED, ""))
                .isEqualTo("Twoja firma została zweryfikowana. Możesz publikować zapotrzebowania.");
    }

    @Test
    void sendsOnlyAccountDecisionsToUserWhoTurnedEmailsOff() throws Exception {
        UUID recruiter = UUID.randomUUID();
        mockMvc.perform(get("/api/notifications/email-settings").with(user(recruiter)))
                .andExpect(jsonPath("$.enabled").value(true));
        mockMvc.perform(put("/api/notifications/email-settings").with(user(recruiter))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
        mockMvc.perform(get("/api/notifications/email-settings").with(user(recruiter)))
                .andExpect(jsonPath("$.enabled").value(false));
        notify(recruiter, NotificationType.CANDIDATE_INTERESTED, "Acme");
        notifyAboutVerification(recruiter, NotificationType.EMPLOYER_VERIFIED, "Acme");
        makeReady(recruiter);

        emailNotificationService.sendPendingEmails();

        List<ReceivedMail> mails = mailpit.mailsTo(recruiter + "@example.com");
        assertThat(mails).extracting(ReceivedMail::subject)
                .containsExactly("Firma „Acme” została zweryfikowana. Możesz publikować zapotrzebowania.");
        assertThat(mails.getFirst().text()).doesNotContain("Kandydat jest zainteresowany");
        assertThat(statusesOf(recruiter)).containsExactlyInAnyOrder("SENT", "SKIPPED");
    }

    @Test
    void skipsUnconfirmedAddressesAndUnknownAccounts() {
        UUID unconfirmed = UUID.randomUUID();
        UUID unknown = UUID.randomUUID();
        accounts.script(unconfirmed, () -> Optional.of(new UserAccount(unconfirmed + "@example.com", "Jan", false)));
        accounts.script(unknown, Optional::empty);
        notify(unconfirmed, NotificationType.MATCH_PROPOSED, "Acme");
        notify(unknown, NotificationType.MATCH_PROPOSED, "Acme");
        makeReady(unconfirmed);
        makeReady(unknown);

        emailNotificationService.sendPendingEmails();

        assertThat(mailpit.mailsTo(unconfirmed + "@example.com")).isEmpty();
        assertThat(statusesOf(unconfirmed)).containsOnly("SKIPPED");
        assertThat(statusesOf(unknown)).containsOnly("SKIPPED");
    }

    @Test
    void retriesFailuresAndGivesUpAfterMaximumAttempts() {
        UUID candidate = UUID.randomUUID();
        accounts.script(candidate, () -> {
            throw new IllegalStateException("identity provider is down");
        });
        notify(candidate, NotificationType.RECRUITER_CONFIRMED, "Acme");
        makeReady(candidate);

        for (int attempt = 1; attempt < MAX_ATTEMPTS; attempt++) {
            emailNotificationService.sendPendingEmails();
        }
        assertThat(statusesOf(candidate)).containsOnly("PENDING");

        emailNotificationService.sendPendingEmails();
        assertThat(statusesOf(candidate)).containsOnly("FAILED");
        accounts.script(candidate, () -> Optional.of(new UserAccount(candidate + "@example.com", "Jan", true)));
        emailNotificationService.sendPendingEmails();
        assertThat(mailpit.mailsTo(candidate + "@example.com")).isEmpty();
    }

    @Test
    void escapesNamesTypedByUsersInHtml() {
        UUID candidate = UUID.randomUUID();
        notify(candidate, NotificationType.MATCH_PROPOSED, "<script>alert(1)</script>");
        makeReady(candidate);

        emailNotificationService.sendPendingEmails();

        String html = mailpit.mailsTo(candidate + "@example.com").getFirst().html();
        assertThat(html).doesNotContain("<script>").contains("&lt;script&gt;alert(1)&lt;/script&gt;");
    }

    @Test
    void leavesClaimedRecipientToItsWorkerUntilTheClaimExpires() {
        UUID candidate = UUID.randomUUID();
        notify(candidate, NotificationType.MATCH_PROPOSED, "Acme");
        makeReady(candidate);
        Instant now = Instant.now();
        List<EmailDeliveryRepository.ClaimedDelivery> firstWorker = transactionTemplate.execute(transaction ->
                deliveryRepository.claimReadyRecipients(1000, MAX_ATTEMPTS, now, now, now.plus(Duration.ofMinutes(5))));
        assertThat(firstWorker).extracting(EmailDeliveryRepository.ClaimedDelivery::recipientUserId).contains(candidate);

        emailNotificationService.sendPendingEmails();

        assertThat(mailpit.mailsTo(candidate + "@example.com")).isEmpty();
        Instant afterExpiry = now.plus(Duration.ofMinutes(6));
        List<EmailDeliveryRepository.ClaimedDelivery> secondWorker = transactionTemplate.execute(transaction ->
                deliveryRepository.claimReadyRecipients(1000, MAX_ATTEMPTS, afterExpiry, afterExpiry, afterExpiry.plus(Duration.ofMinutes(5))));
        assertThat(secondWorker).extracting(EmailDeliveryRepository.ClaimedDelivery::recipientUserId).contains(candidate);
    }

    @Test
    void doesNotResendRowsClaimedByAnotherWorkerWhenNewNotificationsArrive() {
        UUID candidate = UUID.randomUUID();
        notify(candidate, NotificationType.MATCH_PROPOSED, "Acme");
        makeReady(candidate);
        Instant now = Instant.now();
        transactionTemplate.execute(transaction ->
                deliveryRepository.claimReadyRecipients(1000, MAX_ATTEMPTS, now, now, now.plus(Duration.ofMinutes(5))));
        notify(candidate, NotificationType.MATCH_PROPOSED, "Globex");
        makeReady(candidate);

        emailNotificationService.sendPendingEmails();

        List<ReceivedMail> mails = mailpit.mailsTo(candidate + "@example.com");
        assertThat(mails).hasSize(1);
        assertThat(mails.getFirst().text()).contains("Globex").doesNotContain("Acme");
    }

    @Test
    void keepsTheFirstOutcomeOfADelivery() {
        UUID candidate = UUID.randomUUID();
        notify(candidate, NotificationType.MATCH_PROPOSED, "Acme");
        List<UUID> deliveries = jdbcTemplate.queryForList("SELECT id FROM email_delivery WHERE recipient_user_id = ?", UUID.class, candidate);
        transactionTemplate.executeWithoutResult(transaction ->
                deliveryRepository.finish(deliveries, EmailDeliveryRepository.DeliveryOutcome.SKIPPED, Instant.now()));

        transactionTemplate.executeWithoutResult(transaction ->
                deliveryRepository.finish(deliveries, EmailDeliveryRepository.DeliveryOutcome.SENT, Instant.now()));

        assertThat(statusesOf(candidate)).containsOnly("SKIPPED");
    }

    @Test
    void requiresTheSettingInTheRequestAndALoggedInUser() throws Exception {
        mockMvc.perform(put("/api/notifications/email-settings").with(user(UUID.randomUUID()))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/notifications/email-settings")).andExpect(status().isUnauthorized());
    }

    private UUID notify(UUID recipient, NotificationType type, String companyName) {
        UUID matchId = UUID.randomUUID();
        transactionTemplate.executeWithoutResult(transaction -> notificationService.notify(UUID.randomUUID(), recipient, type,
                matchId, UUID.randomUUID(), "Magazynier", companyName));
        return matchId;
    }

    private void notifyAboutVerification(UUID recipient, NotificationType type, String companyName) {
        transactionTemplate.executeWithoutResult(transaction -> notificationService.notify(UUID.randomUUID(), recipient, type,
                null, null, null, companyName));
    }

    private String subjectOfSingleEmail(NotificationType type, String companyName) {
        UUID candidate = UUID.randomUUID();
        notify(candidate, type, companyName);
        makeReady(candidate);
        emailNotificationService.sendPendingEmails();
        List<ReceivedMail> mails = mailpit.mailsTo(candidate + "@example.com");
        assertThat(mails).hasSize(1);
        return mails.getFirst().subject();
    }

    private void makeReady(UUID recipient) {
        jdbcTemplate.update("UPDATE email_delivery SET created_at = created_at - CAST(? AS INTERVAL) WHERE recipient_user_id = ?",
                PAST_COLLECT_WINDOW.toMinutes() + " minutes", recipient);
    }

    private List<String> statusesOf(UUID recipient) {
        return jdbcTemplate.queryForList("SELECT status FROM email_delivery WHERE recipient_user_id = ?", String.class, recipient);
    }

    private static RequestPostProcessor user(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString())).authorities(new SimpleGrantedAuthority("ROLE_CANDIDATE"));
    }
}
