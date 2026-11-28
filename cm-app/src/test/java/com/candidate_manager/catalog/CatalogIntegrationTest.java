package com.candidate_manager.catalog;

import com.candidate_manager.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CatalogIntegrationTest {

    private static final String CITIES = "/api/catalog/cities";
    private static final String SKILLS = "/api/catalog/skills";
    private static final String FIELDS_OF_STUDY = "/api/catalog/fields-of-study";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void importsWholeCatalogs() {
        assertThat(count("city")).isGreaterThan(40_000);
        assertThat(count("skill")).isGreaterThan(10_000);
        assertThat(count("skill_alias")).isGreaterThan(count("skill") * 2);
        assertThat(count("field_of_study")).isEqualTo(115);
    }

    @Test
    void findsCitiesWithoutPolishCharacters() throws Exception {
        suggest(CITIES, "krakow")
                .andExpect(jsonPath("$[0].name").value("Kraków"))
                .andExpect(jsonPath("$[0].voivodeship").value("małopolskie"));
        suggest(CITIES, "LODZ").andExpect(jsonPath("$[0].name").value("Łódź"));
    }

    @Test
    void ranksExactMatchBeforeLargerPlacesStartingWithKeyword() throws Exception {
        suggest(CITIES, "Wola").andExpect(jsonPath("$[0].name").value("Wola"));
        suggest(CITIES, "warsz").andExpect(jsonPath("$[0].name").value("Warszawa"));
    }

    @Test
    void matchesShortKeywordsOnlyAtTheStartOfName() throws Exception {
        suggest(CITIES, "Ło", 20)
                .andExpect(jsonPath("$", hasSize(20)))
                .andExpect(jsonPath("$[0].name").value("Łódź"))
                .andExpect(jsonPath("$[*].name", everyItem(matchesPattern("^[ŁL][oó].*"))));
    }

    @Test
    void tellsApartVillagesWithTheSameName() throws Exception {
        String body = suggest(CITIES, "Nowa Wieś", 20).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<String>>read(body, "$[*].municipality"))
                .doesNotContainNull()
                .hasSizeGreaterThan(10)
                .doesNotHaveDuplicates();
    }

    @Test
    void listsFieldsOfStudyGroupedByArea() throws Exception {
        mockMvc.perform(get(FIELDS_OF_STUDY).with(anyUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(10)))
                .andExpect(jsonPath("$[5].code").value("06"))
                .andExpect(jsonPath("$[5].fields[*].name", hasItem("Tworzenie i analizowanie oprogramowania i aplikacji")));
    }

    @Test
    void suggestsSkillsByPolishLabelWithoutPolishCharacters() throws Exception {
        suggest(SKILLS, "zarzadzanie projektami")
                .andExpect(jsonPath("$[0].label").value("zarządzanie projektami"))
                .andExpect(jsonPath("$[0].matchedAlias").doesNotExist());
    }

    @Test
    void suggestsPolishSkillForEnglishAlias() throws Exception {
        suggest(SKILLS, "project management")
                .andExpect(jsonPath("$[?(@.label == 'zarządzanie projektami')].matchedAlias", hasItem("project management")));
        suggest(SKILLS, "java")
                .andExpect(jsonPath("$[0].label").value("Java (programowanie komputerowe)"))
                .andExpect(jsonPath("$[0].matchedAlias").value("Java"));
    }

    @Test
    void suggestsSkillsForShortAndSymbolKeywords() throws Exception {
        suggest(SKILLS, "c++").andExpect(jsonPath("$[0].label").value("C++"));
        suggest(SKILLS, "c").andExpect(jsonPath("$", hasSize(10)));
    }

    @Test
    void suggestsEachSkillOnce() throws Exception {
        String body = suggest(SKILLS, "zarządzanie", 20).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<String>>read(body, "$[*].id"))
                .hasSize(20)
                .doesNotHaveDuplicates();
    }

    @Test
    void ignoresLikeWildcardsInKeyword() throws Exception {
        suggest(SKILLS, "%").andExpect(jsonPath("$", hasSize(0)));
        suggest(CITIES, "_").andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void rejectsKeywordsAndSizesOutsideLimits() throws Exception {
        mockMvc.perform(get(SKILLS).param("keyword", "a".repeat(101)).with(anyUser()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("keyword"));
        mockMvc.perform(get(CITIES).param("keyword", " ").with(anyUser()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(CITIES).param("keyword", "krakow").param("size", "21").with(anyUser()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("size"));
    }

    @Test
    void requiresToken() throws Exception {
        mockMvc.perform(get(CITIES).param("keyword", "krakow")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(FIELDS_OF_STUDY)).andExpect(status().isUnauthorized());
    }

    @Test
    void answersServiceUnavailableWhenSuggestionsTakeTooLong() throws Exception {
        CountDownLatch tableLocked = new CountDownLatch(1);
        CountDownLatch requestFinished = new CountDownLatch(1);
        CompletableFuture<Void> lockHolder = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(transaction -> {
            jdbcTemplate.execute("LOCK TABLE city IN ACCESS EXCLUSIVE MODE");
            tableLocked.countDown();
            awaitQuietly(requestFinished);
        }));
        assertThat(tableLocked.await(10, TimeUnit.SECONDS)).isTrue();

        long startedAt = System.nanoTime();
        try {
            mockMvc.perform(get(CITIES).param("keyword", "krakow").with(anyUser()))
                    .andExpect(status().isServiceUnavailable());
        } finally {
            requestFinished.countDown();
        }
        lockHolder.get(10, TimeUnit.SECONDS);
        assertThat(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startedAt)).isLessThanOrEqualTo(5);
    }

    private ResultActions suggest(String path, String keyword) throws Exception {
        return suggest(path, keyword, 10);
    }

    private ResultActions suggest(String path, String keyword, int size) throws Exception {
        return mockMvc.perform(get(path).param("keyword", keyword).param("size", String.valueOf(size)).with(anyUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(lessThanOrEqualTo(size))));
    }

    private static RequestPostProcessor anyUser() {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString()));
    }

    private long count(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
