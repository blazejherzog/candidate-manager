package com.candidate_manager;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ApplicationStartupIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Flyway flyway;

    @Test
    void appliesAllFlywayMigrationsSuccessfully() {
        MigrationInfo[] applied = flyway.info().applied();

        assertThat(applied).isNotEmpty();
        assertThat(Arrays.stream(applied).allMatch(migration -> migration.getState().isApplied()
                && !migration.getState().isFailed())).isTrue();
        assertThat(flyway.info().pending()).isEmpty();
    }

    @Test
    void createsProcessedEventTable() {
        String table = jdbcTemplate.queryForObject("SELECT CAST(to_regclass('processed_event') AS text)", String.class);

        assertThat(table).isEqualTo("processed_event");
    }
}
