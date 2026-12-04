package com.candidate_manager.shared.config.messaging.operations.application;

import java.time.Duration;

public record OperationsAlert(String key, String subject, String text) {

    public static final String OUTBOX_KEY = "outbox";
    private static final String SUBJECT_PREFIX = "Candidate Manager: ";

    public static OperationsAlert deadLetters(String queue, long messageCount) {
        return new OperationsAlert(queue,
                SUBJECT_PREFIX + "wiadomości w kolejce błędów " + queue,
                """
                        Kolejka błędów %s zawiera wiadomości: %d.

                        Ich przetwarzanie nie powiodło się mimo ponownych prób. Po usunięciu przyczyny (logi aplikacji)
                        można je przetworzyć ponownie na stronie administracyjnej „Kolejki błędów”. Odbiorcy pomijają
                        zdarzenia już przetworzone, więc ponowne przetworzenie niczego nie powieli.
                        """.formatted(queue, messageCount));
    }

    public static OperationsAlert unroutableMessages(String queue, long messageCount) {
        return new OperationsAlert(queue,
                SUBJECT_PREFIX + "wiadomości bez odbiorcy w " + queue,
                """
                        Kolejka %s zawiera wiadomości: %d.

                        Żadna kolejka nie była powiązana z ich kluczem routingu, więc nie trafiły do żadnego odbiorcy.
                        Należy sprawdzić konfigurację rabbitmq.queues. Tych wiadomości nie da się przetworzyć ponownie
                        z aplikacji; można je obejrzeć w panelu RabbitMQ.
                        """.formatted(queue, messageCount));
    }

    public static OperationsAlert outboxBacklog(Duration oldestPendingAge, Duration threshold) {
        return new OperationsAlert(OUTBOX_KEY,
                SUBJECT_PREFIX + "zdarzenia czekają w outboxie",
                """
                        Najstarsze niewysłane zdarzenie w tabeli outbox_event czeka od %d min (próg: %d min).

                        Zdarzenia nie docierają do RabbitMQ. Należy sprawdzić dostępność brokera i logi OutboxRelay:
                        wiersz, którego nie da się wysłać, blokuje wszystkie kolejne.
                        """.formatted(oldestPendingAge.toMinutes(), threshold.toMinutes()));
    }
}
