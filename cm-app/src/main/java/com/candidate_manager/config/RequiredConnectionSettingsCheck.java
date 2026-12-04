package com.candidate_manager.config;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.amqp.RabbitConnectionDetails;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

@Component
class RequiredConnectionSettingsCheck implements BeanPostProcessor {

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        List<String> missingSettings = new ArrayList<>();
        if (bean instanceof JdbcConnectionDetails database) {
            requireText(database.getUsername(), "spring.datasource.username (DATABASE_USERNAME)", missingSettings);
            requireText(database.getPassword(), "spring.datasource.password (DATABASE_PASSWORD)", missingSettings);
        }
        if (bean instanceof RabbitConnectionDetails broker) {
            requireText(broker.getFirstAddress().host(), "spring.rabbitmq.host (RABBITMQ_HOST)", missingSettings);
            requireText(broker.getUsername(), "spring.rabbitmq.username (RABBITMQ_USERNAME)", missingSettings);
            requireText(broker.getPassword(), "spring.rabbitmq.password (RABBITMQ_PASSWORD)", missingSettings);
        }
        if (bean instanceof JavaMailSenderImpl mailSender) {
            requireText(mailSender.getHost(), "spring.mail.host (SMTP_HOST)", missingSettings);
            if (mailSender.getPort() <= 0) {
                missingSettings.add("spring.mail.port (SMTP_PORT)");
            }
        }
        if (!missingSettings.isEmpty()) {
            throw new IllegalStateException("Required settings are not set: %s. Set the environment variables listed in docs/production.md."
                    .formatted(String.join(", ", missingSettings)));
        }
        return bean;
    }

    private static void requireText(String value, String setting, List<String> missingSettings) {
        if (!StringUtils.hasText(value)) {
            missingSettings.add(setting);
        }
    }
}
