package com.candidate_manager.notification.application;

import com.candidate_manager.notification.domain.Notification;
import com.candidate_manager.notification.domain.NotificationType;

import java.util.List;
import java.util.Set;

final class NotificationEmailContent {

    static final Set<NotificationType> ACCOUNT_NOTIFICATIONS = Set.of(NotificationType.EMPLOYER_VERIFIED, NotificationType.EMPLOYER_REJECTED);

    private NotificationEmailContent() {
    }

    static EmailItem itemOf(Notification notification, String frontendUrl) {
        String company = notification.getCompanyName() != null ? notification.getCompanyName() : "Pracodawca";
        String position = notification.getPositionName();
        String matchLink = frontendUrl + "/matches/" + notification.getMatchId();
        return switch (notification.getType()) {
            case MATCH_PROPOSED -> new EmailItem("%s jest zainteresowany Twoim profilem na stanowisko „%s”.".formatted(company, position),
                    "Zobacz propozycję", matchLink);
            case CANDIDATE_INTERESTED -> new EmailItem("Kandydat jest zainteresowany stanowiskiem „%s”. Możesz zobaczyć jego dane.".formatted(position),
                    "Zobacz kandydata", matchLink);
            case RECRUITER_CONFIRMED -> new EmailItem("%s potwierdził zainteresowanie na stanowisko „%s”. Wkrótce zaproponuje termin rozmowy.".formatted(company, position),
                    "Zobacz szczegóły", matchLink);
            case RECRUITER_DECLINED -> new EmailItem("%s nie będzie kontynuować rekrutacji na stanowisko „%s”. Dziękujemy za zainteresowanie.".formatted(company, position),
                    "Zobacz szczegóły", matchLink);
            case MEETING_PROPOSED -> new EmailItem("%s proponuje terminy rozmowy na stanowisko „%s”. Wybierz jeden z nich.".formatted(company, position),
                    "Wybierz termin", matchLink);
            case MEETING_SCHEDULED -> new EmailItem("Rozmowa na stanowisko „%s” jest umówiona.".formatted(position),
                    "Zobacz termin", matchLink);
            case MEETING_SLOT_TAKEN -> new EmailItem("Wybrany termin rozmowy na stanowisko „%s” jest już zajęty. Wybierz inny.".formatted(position),
                    "Wybierz inny termin", matchLink);
            case MEETING_NEEDS_NEW_SLOTS -> new EmailItem("Terminy rozmowy na stanowisko „%s” nie są już dostępne. Zaproponuj kandydatowi nowe.".formatted(position),
                    "Zaproponuj terminy", matchLink);
            case MEETING_RESCHEDULED -> new EmailItem("%s zmienia termin rozmowy na stanowisko „%s”. Wybierz nowy termin.".formatted(company, position),
                    "Wybierz termin", matchLink);
            case MEETING_CANCELLED_BY_RECRUITER -> new EmailItem("Rozmowa na stanowisko „%s” została odwołana przez pracodawcę.".formatted(position),
                    "Zobacz szczegóły", matchLink);
            case MEETING_CANCELLED_BY_CANDIDATE -> new EmailItem("Kandydat odwołał rozmowę na stanowisko „%s”.".formatted(position),
                    "Zobacz szczegóły", matchLink);
            case MEETING_RESCHEDULE_REQUESTED -> new EmailItem("Kandydat prosi o inny termin rozmowy na stanowisko „%s”. Zaproponuj nowe terminy.".formatted(position),
                    "Zaproponuj terminy", matchLink);
            case EMPLOYER_VERIFIED -> new EmailItem("Firma „%s” została zweryfikowana. Możesz publikować zapotrzebowania.".formatted(company),
                    "Przejdź do firmy", frontendUrl + "/recruiter/company");
            case EMPLOYER_REJECTED -> new EmailItem("Weryfikacja firmy „%s” została odrzucona. Sprawdź powód w profilu firmy.".formatted(company),
                    "Sprawdź powód", frontendUrl + "/recruiter/company");
        };
    }

    static String subjectOf(List<EmailItem> items) {
        if (items.size() == 1) {
            return items.getFirst().text();
        }
        return "Masz %d nowe powiadomienia w Candidate Manager".formatted(items.size());
    }
}
