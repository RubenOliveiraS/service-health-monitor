package io.github.rubenoliveiras.healthmonitor.api;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rubenoliveiras.healthmonitor.domain.CheckResult;
import io.github.rubenoliveiras.healthmonitor.domain.CheckResultRepository;
import io.github.rubenoliveiras.healthmonitor.domain.Incident;
import io.github.rubenoliveiras.healthmonitor.domain.IncidentRepository;
import io.github.rubenoliveiras.healthmonitor.domain.MonitoredService;
import io.github.rubenoliveiras.healthmonitor.domain.MonitoredServiceRepository;
import io.github.rubenoliveiras.healthmonitor.support.PostgresTestBase;
import io.github.rubenoliveiras.healthmonitor.support.StubServer;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "monitor.scheduling.enabled=false",
        "monitor.admin.username=admin",
        "monitor.admin.password=correct-horse-battery",
        "monitor.status-page.title=Example status"})
@AutoConfigureMockMvc
class ApiIntegrationTest extends PostgresTestBase {

    private static final String PASSWORD = "correct-horse-battery";
    private static final StubServer SERVER = StubServer.start().respond("/ok", 200).respond("/down", 503);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private MonitoredServiceRepository services;
    @Autowired
    private CheckResultRepository results;
    @Autowired
    private IncidentRepository incidents;

    private Instant workerDownSince;

    @AfterAll
    static void stopServer() {
        SERVER.close();
    }

    /**
     * api:    3 checks in the last 24 h (2 up) and 1 more 10 days ago (up) → 66.67 % and 75 %;
     *         one incident 5 days ago, resolved.
     * worker: down now, incident open for 30 minutes.
     * old:    disabled, must not appear in public endpoints.
     */
    @BeforeEach
    void seed() {
        incidents.deleteAll();
        results.deleteAll();
        services.deleteAll();
        Instant now = Instant.now();

        MonitoredService api = services.save(service("api", SERVER.url("/ok"), now));
        results.save(new CheckResult(api, now.minus(Duration.ofHours(3)), true, 200, 40, null));
        results.save(new CheckResult(api, now.minus(Duration.ofHours(2)), false, 503, 35, "Expected HTTP 200 but got 503"));
        results.save(new CheckResult(api, now.minus(Duration.ofHours(1)), true, 200, 42, null));
        results.save(new CheckResult(api, now.minus(Duration.ofDays(10)), true, 200, 50, null));
        Incident past = new Incident(api, now.minus(Duration.ofDays(5)), "Connection refused");
        past.resolve(now.minus(Duration.ofDays(5)).plus(Duration.ofMinutes(4)));
        incidents.save(past);

        MonitoredService worker = services.save(service("worker", SERVER.url("/down"), now));
        workerDownSince = now.minus(Duration.ofMinutes(30));
        results.save(new CheckResult(worker, workerDownSince, false, null, 10_000, "Connection refused"));
        results.save(new CheckResult(worker, now.minus(Duration.ofMinutes(29)), false, null, 10_000, "Connection refused"));
        incidents.save(new Incident(worker, workerDownSince, "Connection refused"));

        MonitoredService old = service("old", SERVER.url("/ok"), now);
        old.disable();
        services.save(old);
    }

    private static MonitoredService service(String name, String url, Instant now) {
        return new MonitoredService(name, url, 200, Duration.ofSeconds(5), now);
    }

    @Test
    void statusIsPublicAndSummarisesEveryEnabledService() throws Exception {
        mvc.perform(get("/api/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Example status"))
                .andExpect(jsonPath("$.overall").value("PARTIAL_OUTAGE"))
                .andExpect(jsonPath("$.services", hasSize(2)))
                .andExpect(jsonPath("$.services[0].name").value("api"))
                .andExpect(jsonPath("$.services[0].state").value("UP"))
                .andExpect(jsonPath("$.services[0].uptime24h").value(66.67))
                .andExpect(jsonPath("$.services[0].uptime90d").value(75.0))
                .andExpect(jsonPath("$.services[0].lastResponseTimeMs").value(42))
                .andExpect(jsonPath("$.services[1].name").value("worker"))
                .andExpect(jsonPath("$.services[1].state").value("DOWN"))
                .andExpect(jsonPath("$.services[1].uptime24h").value(0.0))
                .andExpect(jsonPath("$.services[1].downSince").exists());
    }

    @Test
    void publicStatusDoesNotRevealUrlsOrErrorMessages() throws Exception {
        mvc.perform(get("/api/status"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("127.0.0.1"))))
                .andExpect(content().string(not(containsString("Connection refused"))));
    }

    @Test
    void uptimeReturnsEveryDayOfTheRange() throws Exception {
        mvc.perform(get("/api/services/api/uptime").param("days", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.service").value("api"))
                .andExpect(jsonPath("$.daily", hasSize(3)))
                .andExpect(jsonPath("$.uptime").value(66.67));
    }

    @Test
    void unknownServiceIsA404ProblemDetail() throws Exception {
        mvc.perform(get("/api/services/nope/uptime"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.title").value("Service not found"))
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void outOfRangeParametersAreRejected() throws Exception {
        mvc.perform(get("/api/services/api/uptime").param("days", "0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/services/api/uptime").param("days", "91")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/incidents").param("size", "500")).andExpect(status().isBadRequest());
    }

    @Test
    void incidentsAreListedNewestFirstWithPaging() throws Exception {
        mvc.perform(get("/api/incidents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].service").value("worker"))
                .andExpect(jsonPath("$.content[0].open").value(true))
                .andExpect(jsonPath("$.content[1].service").value("api"))
                .andExpect(jsonPath("$.content[1].durationSeconds").value(240));

        mvc.perform(get("/api/incidents").param("size", "1"))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.totalPages").value(2));

        mvc.perform(get("/api/incidents").param("service", "api"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void adminEndpointsNeedTheRightCredentials() throws Exception {
        mvc.perform(get("/api/admin/services"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("WWW-Authenticate"));
        mvc.perform(get("/api/admin/services").with(httpBasic("admin", "wrong-password-123")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminSeesEveryServiceWithItsUrlAndLastError() throws Exception {
        mvc.perform(get("/api/admin/services").with(httpBasic("admin", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[1].name").value("old"))
                .andExpect(jsonPath("$[1].enabled").value(false))
                .andExpect(jsonPath("$[2].name").value("worker"))
                .andExpect(jsonPath("$[2].url").value(SERVER.url("/down")))
                .andExpect(jsonPath("$[2].lastError").value("Connection refused"))
                .andExpect(jsonPath("$[2].openIncidentCause").value("Connection refused"));
    }

    @Test
    void adminCanRunTheChecksNow() throws Exception {
        mvc.perform(post("/api/admin/checks").with(httpBasic("admin", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].service").value("api"))
                .andExpect(jsonPath("$[0].up").value(true))
                .andExpect(jsonPath("$[1].service").value("worker"))
                .andExpect(jsonPath("$[1].httpStatus").value(503));
    }

    @Test
    void apiDocumentationAndHealthArePublic() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/api/status")));
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void anythingNotListedIsDenied() throws Exception {
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/status")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/env").with(httpBasic("admin", PASSWORD))).andExpect(status().isForbidden());
    }
}
