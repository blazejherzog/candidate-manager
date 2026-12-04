package com.candidate_manager.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.amqp.RabbitConnectionDetails;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RequiredConnectionSettingsCheckTest {

    private final RequiredConnectionSettingsCheck check = new RequiredConnectionSettingsCheck();

    @Test
    void namesMissingDatabaseCredentials() {
        assertThatThrownBy(() -> check.postProcessAfterInitialization(database("", null), "jdbcConnectionDetails"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DATABASE_USERNAME")
                .hasMessageContaining("DATABASE_PASSWORD");
    }

    @Test
    void leavesEmptyDatabaseUrlToSpringDataSourceFailure() {
        JdbcConnectionDetails detailsFailingOnUrl = new JdbcConnectionDetails() {
            @Override
            public String getUsername() {
                return "cm";
            }

            @Override
            public String getPassword() {
                return "secret";
            }

            @Override
            public String getJdbcUrl() {
                throw new IllegalStateException("Spring reports an empty DATABASE_URL itself");
            }
        };

        assertThat(check.postProcessAfterInitialization(detailsFailingOnUrl, "jdbcConnectionDetails")).isSameAs(detailsFailingOnUrl);
    }

    @Test
    void namesMissingBrokerSettings() {
        assertThatThrownBy(() -> check.postProcessAfterInitialization(broker("", "", ""), "rabbitConnectionDetails"))
                .hasMessageContaining("RABBITMQ_HOST")
                .hasMessageContaining("RABBITMQ_USERNAME")
                .hasMessageContaining("RABBITMQ_PASSWORD");
    }

    @Test
    void namesMissingSmtpSettings() {
        assertThatThrownBy(() -> check.postProcessAfterInitialization(new JavaMailSenderImpl(), "mailSender"))
                .hasMessageContaining("SMTP_HOST")
                .hasMessageContaining("SMTP_PORT");
    }

    @Test
    void namesSmtpPortZeroAsMissing() {
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        mailSender.setHost("smtp.example.com");
        mailSender.setPort(0);

        assertThatThrownBy(() -> check.postProcessAfterInitialization(mailSender, "mailSender"))
                .hasMessageContaining("SMTP_PORT")
                .hasMessageNotContaining("SMTP_HOST");
    }

    @Test
    void acceptsCompleteSettings() {
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        mailSender.setHost("smtp.example.com");
        mailSender.setPort(587);

        assertThat(check.postProcessAfterInitialization(database("cm", "secret"), "jdbcConnectionDetails")).isNotNull();
        assertThat(check.postProcessAfterInitialization(broker("rabbit.internal", "cm", "secret"), "rabbitConnectionDetails")).isNotNull();
        assertThat(check.postProcessAfterInitialization(mailSender, "mailSender")).isSameAs(mailSender);
    }

    private static JdbcConnectionDetails database(String username, String password) {
        return new JdbcConnectionDetails() {
            @Override
            public String getUsername() {
                return username;
            }

            @Override
            public String getPassword() {
                return password;
            }

            @Override
            public String getJdbcUrl() {
                return "jdbc:postgresql://db.internal:5432/candidate_manager";
            }
        };
    }

    private static RabbitConnectionDetails broker(String host, String username, String password) {
        return new RabbitConnectionDetails() {
            @Override
            public String getUsername() {
                return username;
            }

            @Override
            public String getPassword() {
                return password;
            }

            @Override
            public List<Address> getAddresses() {
                return List.of(new Address(host, 5672));
            }
        };
    }
}
