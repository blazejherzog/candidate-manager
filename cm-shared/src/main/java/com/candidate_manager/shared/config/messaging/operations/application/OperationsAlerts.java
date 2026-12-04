package com.candidate_manager.shared.config.messaging.operations.application;

import com.candidate_manager.shared.config.messaging.operations.infrastructure.OperationsAlertThrottle;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

@Slf4j
@Service
public class OperationsAlerts {

    private final OperationsAlertThrottle throttle;
    private final JavaMailSender mailSender;
    private final OperationsAlertProperties properties;
    private final String sender;
    private final Clock clock;

    public OperationsAlerts(OperationsAlertThrottle throttle, JavaMailSender mailSender, OperationsAlertProperties properties,
                            @Value("${email-notifications.from}") String sender, Clock clock) {
        this.throttle = throttle;
        this.mailSender = mailSender;
        this.properties = properties;
        this.sender = sender;
        this.clock = clock;
    }

    public boolean raise(OperationsAlert alert) {
        if (!throttle.claim(alert.key(), Instant.now(clock), properties.repeatInterval())) {
            log.debug("Operations alert {} was already raised within {}", alert.key(), properties.repeatInterval());
            return false;
        }
        log.error("Operations alert {}: {}\n{}", alert.key(), alert.subject(), alert.text());
        if (properties.hasRecipient()) {
            send(alert);
        }
        return true;
    }

    private void send(OperationsAlert alert) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(sender);
        message.setTo(properties.recipient());
        message.setSubject(alert.subject());
        message.setText(alert.text());
        try {
            mailSender.send(message);
        } catch (MailException sendFailure) {
            log.error("Could not send operations alert {} by e-mail; it is not retried", alert.key(), sendFailure);
        }
    }
}
