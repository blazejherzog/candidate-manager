package com.candidate_manager.auth;

import com.candidate_manager.KeycloakTestContainer;
import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.auth.application.RegistrationRateLimitExceededException;
import com.candidate_manager.auth.application.RegistrationRateLimitProperties;
import com.candidate_manager.auth.application.RegistrationRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.web.ServerProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static com.candidate_manager.auth.UniqueClientAddress.fromClientAddress;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RegistrationRateLimitIntegrationTest {

    private static final String CANDIDATE_ENDPOINT = "/api/auth/register/candidate";
    private static final String RECRUITER_ENDPOINT = "/api/auth/register/recruiter";
    private static final Instant FIRST_FUTURE_WINDOW = Instant.parse("2100-01-01T00:00:00Z");
    private static final AtomicInteger NEXT_FUTURE_WINDOW = new AtomicInteger();
    private static final int PARALLEL_ATTEMPTS = 20;
    private static final int SECONDS_IN_AN_HOUR = 3600;
    private static final Duration MINIMUM_TIME_LEFT_IN_CURRENT_WINDOW = Duration.ofSeconds(60);
    private static final String INVALID_ADDRESS_KEY = "ip:invalid";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private KeycloakTestContainer keycloak;

    @Autowired
    private RegistrationRateLimiter registrationRateLimiter;

    @Autowired
    private RegistrationRateLimitProperties limits;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    @Autowired
    private ServerProperties serverProperties;

    @Test
    void rejectsEleventhAttemptFromOneAddressWithinAnHourBeforeReachingKeycloak() throws Exception {
        waitUntilCurrentWindowHasTimeLeft();
        String clientAddress = UniqueClientAddress.next();
        for (int attempt = 0; attempt < limits.perClientAddress(); attempt++) {
            registrationRateLimiter.recordAttempt(clientAddress, uniqueEmail());
        }
        String username = uniqueUsername();

        String retryAfter = register(CANDIDATE_ENDPOINT, username, emailOf(username), fromClientAddress(clientAddress))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.detail").value("Too many registration attempts; try again later"))
                .andReturn().getResponse().getHeader(HttpHeaders.RETRY_AFTER);

        assertThat(Integer.parseInt(retryAfter)).isBetween(1, SECONDS_IN_AN_HOUR);
        assertThat(keycloak.userExists(username)).isFalse();
        assertThat(attemptsInCurrentWindow("ip:" + clientAddress)).isEqualTo(limits.perClientAddress());
    }

    @Test
    void rejectsAttemptAboveEmailLimitFromAnotherAddressAndRollsBackItsAddressCount() throws Exception {
        waitUntilCurrentWindowHasTimeLeft();
        String username = uniqueUsername();
        String email = emailOf(username);
        for (int attempt = 0; attempt < limits.perEmail(); attempt++) {
            registrationRateLimiter.recordAttempt(UniqueClientAddress.next(), "  " + email.toUpperCase() + " ");
        }

        String rejectedClientAddress = UniqueClientAddress.next();

        register(RECRUITER_ENDPOINT, username, email, fromClientAddress(rejectedClientAddress))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        assertThat(keycloak.userExists(username)).isFalse();
        assertThat(attemptsInCurrentWindow("ip:" + rejectedClientAddress)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM registration_attempt WHERE limit_key LIKE ?",
                Integer.class, "%" + username + "%")).isZero();
    }

    @Test
    void countsAttemptsThatFailAfterTheCheckButNotInvalidBodies() throws Exception {
        waitUntilCurrentWindowHasTimeLeft();
        String clientAddress = UniqueClientAddress.next();
        String username = uniqueUsername();
        register(CANDIDATE_ENDPOINT, username, emailOf(username), fromClientAddress(clientAddress))
                .andExpect(status().isCreated());

        register(CANDIDATE_ENDPOINT, username, uniqueEmail(), fromClientAddress(clientAddress))
                .andExpect(status().isConflict());
        register(CANDIDATE_ENDPOINT, username, "not-an-email", fromClientAddress(clientAddress))
                .andExpect(status().isBadRequest());

        assertThat(attemptsInCurrentWindow("ip:" + clientAddress)).isEqualTo(2);
    }

    @Test
    void startsCountingAgainInTheNextWindow() {
        Instant windowStart = uniqueFutureWindow();
        Instant lastSecondsOfWindow = windowStart.plus(Duration.ofMinutes(59)).plusSeconds(30).plusMillis(500);
        String clientAddress = UniqueClientAddress.next();
        for (int attempt = 0; attempt < limits.perClientAddress(); attempt++) {
            registrationRateLimiter.recordAttempt(clientAddress, uniqueEmail(), windowStart.plusSeconds(attempt));
        }

        assertThatThrownBy(() -> registrationRateLimiter.recordAttempt(clientAddress, uniqueEmail(), lastSecondsOfWindow))
                .isInstanceOfSatisfying(RegistrationRateLimitExceededException.class, exceeded ->
                        assertThat(exceeded.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("30"));
        registrationRateLimiter.recordAttempt(clientAddress, uniqueEmail(), windowStart.plus(1, ChronoUnit.HOURS));

        assertThat(attempts("ip:" + clientAddress, windowStart)).isEqualTo(limits.perClientAddress());
        assertThat(attempts("ip:" + clientAddress, windowStart.plus(1, ChronoUnit.HOURS))).isEqualTo(1);
    }

    @Test
    void letsExactlyTheLimitThroughWhenAttemptsFromOneAddressRunInParallel() throws Exception {
        Instant now = uniqueFutureWindow().plusSeconds(10);
        String clientAddress = UniqueClientAddress.next();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(PARALLEL_ATTEMPTS);
        List<Future<Boolean>> attempts = new ArrayList<>();
        try {
            for (int attempt = 0; attempt < PARALLEL_ATTEMPTS; attempt++) {
                String email = uniqueEmail();
                attempts.add(executor.submit(() -> {
                    start.await();
                    try {
                        registrationRateLimiter.recordAttempt(clientAddress, email, now);
                        return true;
                    } catch (RegistrationRateLimitExceededException exceeded) {
                        return false;
                    }
                }));
            }
            start.countDown();
            int allowedAttempts = 0;
            for (Future<Boolean> attempt : attempts) {
                if (attempt.get(30, TimeUnit.SECONDS)) {
                    allowedAttempts++;
                }
            }

            assertThat(allowedAttempts).isEqualTo(limits.perClientAddress());
        } finally {
            executor.shutdownNow();
        }
        assertThat(attempts("ip:" + clientAddress, now.truncatedTo(ChronoUnit.HOURS))).isEqualTo(limits.perClientAddress());
    }

    @Test
    void rejectsAttemptsAboveGlobalLimitFromDistinctAddressesAndEmails() {
        Instant windowStart = uniqueFutureWindow();
        jdbcTemplate.update("INSERT INTO registration_attempt (limit_key, window_start, attempts) VALUES ('global', ?, ?)",
                Timestamp.from(windowStart), limits.global() - 1);
        registrationRateLimiter.recordAttempt(UniqueClientAddress.next(), uniqueEmail(), windowStart);
        String rejectedClientAddress = UniqueClientAddress.next();

        assertThatThrownBy(() -> registrationRateLimiter.recordAttempt(rejectedClientAddress, uniqueEmail(), windowStart))
                .isInstanceOf(RegistrationRateLimitExceededException.class);

        assertThat(attempts("global", windowStart)).isEqualTo(limits.global());
        assertThat(attempts("ip:" + rejectedClientAddress, windowStart)).isZero();
    }

    @Test
    void sharesOneLimitAcrossAddressesOfOneIpv6Slash64WrittenInDifferentWays() {
        Instant windowStart = uniqueFutureWindow();
        List<String> addressesInOneSlash64 = List.of(
                "2001:db8:1:2::1", "2001:0db8:0001:0002:0000:0000:0000:0002", "2001:DB8:1:2:ffff::3",
                "2001:db8:1:2:0:0:0:4", "2001:db8:1:2:a:b:c:d", "2001:db8:1:2::5", "2001:db8:1:2::6",
                "2001:db8:1:2::7", "2001:db8:1:2::8", "2001:db8:1:2::9");
        addressesInOneSlash64.forEach(address -> registrationRateLimiter.recordAttempt(address, uniqueEmail(), windowStart));

        assertThatThrownBy(() -> registrationRateLimiter.recordAttempt("2001:db8:1:2::abcd", uniqueEmail(), windowStart))
                .isInstanceOf(RegistrationRateLimitExceededException.class);
        registrationRateLimiter.recordAttempt("2001:db8:1:3::1", uniqueEmail(), windowStart);

        assertThat(addressesInOneSlash64).hasSize(limits.perClientAddress());
        assertThat(attempts("ip:2001:db8:1:2::/64", windowStart)).isEqualTo(limits.perClientAddress());
        assertThat(attempts("ip:2001:db8:1:3::/64", windowStart)).isEqualTo(1);
    }

    @Test
    void countsIpv4MappedIpv6AddressAsTheIpv4Address() {
        Instant windowStart = uniqueFutureWindow();
        String clientAddress = UniqueClientAddress.next();

        registrationRateLimiter.recordAttempt(clientAddress, uniqueEmail(), windowStart);
        registrationRateLimiter.recordAttempt("::ffff:" + clientAddress, uniqueEmail(), windowStart);

        assertThat(attempts("ip:" + clientAddress, windowStart)).isEqualTo(2);
    }

    @Test
    void countsAnythingButAnIpLiteralAsInvalidAddress() {
        Instant windowStart = uniqueFutureWindow();
        List<String> notIpLiterals = List.of("not-an-address", "example.com", "999.1.1.1", "1.2.3", "fe80::1%eth0",
                "2001:db8::zz", "1:2:3", "", "1:".repeat(30), "x".repeat(500));

        notIpLiterals.forEach(address -> registrationRateLimiter.recordAttempt(address, uniqueEmail(), windowStart));

        assertThat(notIpLiterals).hasSize(limits.perClientAddress());
        assertThat(attempts(INVALID_ADDRESS_KEY, windowStart)).isEqualTo(limits.perClientAddress());
    }

    @Test
    void registersClientWhoseAddressIsNotAnIpLiteral() throws Exception {
        waitUntilCurrentWindowHasTimeLeft();
        String username = uniqueUsername();

        register(CANDIDATE_ENDPOINT, username, emailOf(username), fromClientAddress("unknown"))
                .andExpect(status().isCreated());

        assertThat(attemptsInCurrentWindow(INVALID_ADDRESS_KEY)).isGreaterThanOrEqualTo(1);
    }

    @Test
    void deletesWindowsOlderThanOneDay() {
        Instant now = Instant.now(clock);
        String clientAddress = UniqueClientAddress.next();
        Instant expiredWindow = now.minus(Duration.ofDays(1)).minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.HOURS);
        Instant recentWindow = now.minus(Duration.ofHours(23)).truncatedTo(ChronoUnit.HOURS);
        registrationRateLimiter.recordAttempt(clientAddress, uniqueEmail(), expiredWindow);
        registrationRateLimiter.recordAttempt(clientAddress, uniqueEmail(), recentWindow);

        assertThat(registrationRateLimiter.deleteExpiredWindows(now)).isGreaterThanOrEqualTo(1);

        assertThat(attempts("ip:" + clientAddress, expiredWindow)).isZero();
        assertThat(attempts("ip:" + clientAddress, recentWindow)).isEqualTo(1);
    }

    @Test
    void trustsNoProxyForwardingClientAddressesByDefault() {
        assertThat(serverProperties.getForwardHeadersStrategy()).isEqualTo(ServerProperties.ForwardHeadersStrategy.NATIVE);
        assertThat(serverProperties.getTomcat().getRemoteip().getInternalProxies()).isEmpty();
    }

    private ResultActions register(String endpoint, String username, String email, RequestPostProcessor clientAddress)
            throws Exception {
        return mockMvc.perform(post(endpoint)
                .with(clientAddress)
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody(username, email)));
    }

    private void waitUntilCurrentWindowHasTimeLeft() throws InterruptedException {
        Instant now = Instant.now(clock);
        Duration timeLeftInCurrentWindow = Duration.between(now, now.truncatedTo(ChronoUnit.HOURS).plus(1, ChronoUnit.HOURS));
        if (timeLeftInCurrentWindow.compareTo(MINIMUM_TIME_LEFT_IN_CURRENT_WINDOW) < 0) {
            Thread.sleep(timeLeftInCurrentWindow.plusSeconds(1).toMillis());
        }
    }

    private int attemptsInCurrentWindow(String limitKey) {
        return attempts(limitKey, Instant.now(clock).truncatedTo(ChronoUnit.HOURS));
    }

    private int attempts(String limitKey, Instant windowStart) {
        return jdbcTemplate.queryForList(
                        "SELECT attempts FROM registration_attempt WHERE limit_key = ? AND window_start = ?",
                        Integer.class, limitKey, Timestamp.from(windowStart))
                .stream().findFirst().orElse(0);
    }

    private static Instant uniqueFutureWindow() {
        return FIRST_FUTURE_WINDOW.plus(NEXT_FUTURE_WINDOW.getAndAdd(2), ChronoUnit.HOURS);
    }

    private static String requestBody(String username, String email) {
        return """
                {"username": "%s", "email": "%s", "password": "Secret-pass-1", "firstName": "Jan", "lastName": "Kowalski"}
                """.formatted(username, email);
    }

    private static String emailOf(String username) {
        return username + "@example.com";
    }

    private static String uniqueEmail() {
        return emailOf(uniqueUsername());
    }

    private static String uniqueUsername() {
        return "user" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
