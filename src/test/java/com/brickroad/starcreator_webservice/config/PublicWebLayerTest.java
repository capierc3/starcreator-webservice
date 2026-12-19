package com.brickroad.starcreator_webservice.config;

import com.brickroad.starcreator_webservice.controller.CreationController;
import com.brickroad.starcreator_webservice.controller.ProbabilityReportController;
import com.brickroad.starcreator_webservice.controller.ReportViewController;
import com.brickroad.starcreator_webservice.entity.ud.StarSystem;
import com.brickroad.starcreator_webservice.service.CreationService;
import com.brickroad.starcreator_webservice.service.ProbabilityReportService;
import com.brickroad.starcreator_webservice.service.SystemPersistenceService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

/** Runs the real server, proxy handling and API docs with the services mocked, so no database is needed. */
@SpringBootTest(classes = PublicWebLayerTest.WebOnly.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.rate-limit.daily-limit=2", "app.api-key=secret",
                "app.cors.allowed-origins=https://allowed.example"})
class PublicWebLayerTest {

    @Configuration
    @AutoConfigurationPackage(basePackages = "com.brickroad.starcreator_webservice")
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class,
            FlywayAutoConfiguration.class, JpaRepositoriesAutoConfiguration.class})
    @Import({CreationController.class, ProbabilityReportController.class, ReportViewController.class,
            WebConfig.class, CorsProperties.class, JacksonConfig.class,
            ApiAccessInterceptor.class, DailyRateLimiter.class})
    static class WebOnly {
    }

    private static final String SYSTEM = "/api/v1/solarsystem";

    @LocalServerPort
    private int port;
    @Autowired
    private ObjectMapper mapper;
    @MockitoBean
    private CreationService creation;
    @MockitoBean
    private SystemPersistenceService persistence;
    @MockitoBean
    private ProbabilityReportService reports;

    @BeforeEach
    void setUp() {
        StarSystem system = new StarSystem();
        system.setDescription("x".repeat(5000));
        when(creation.createStarSystem()).thenReturn(system);
    }

    private HttpResponse<String> get(String path, String... headers) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (headers.length > 0) {
            request.headers(headers);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void visitorsBehindTheProxyAreCountedSeparately() throws Exception {
        for (int i = 0; i < 2; i++) {
            assertEquals(200, get(SYSTEM, "X-Forwarded-For", "203.0.113.1").statusCode());
        }
        // A fake address prepended by the visitor must not buy a fresh allowance
        assertEquals(429, get(SYSTEM, "X-Forwarded-For", "9.9.9.9, 203.0.113.1").statusCode());
        assertEquals(200, get(SYSTEM, "X-Forwarded-For", "203.0.113.2").statusCode());
    }

    @Test
    void onlyConfiguredOriginsAreAllowed() throws Exception {
        assertEquals(200, get(SYSTEM, "X-Api-Key", "secret", "Origin", "https://allowed.example").statusCode());
        assertEquals(403, get(SYSTEM, "X-Api-Key", "secret", "Origin", "https://evil.example").statusCode());
    }

    @Test
    void responsesAreCompressed() throws Exception {
        HttpResponse<String> response = get(SYSTEM, "X-Api-Key", "secret", "Accept-Encoding", "gzip");
        assertEquals("gzip", response.headers().firstValue("Content-Encoding").orElse(null));
    }

    @Test
    void docsShowOnlyPublicEndpoints() throws Exception {
        assertEquals(200, get("/swagger-ui/index.html").statusCode());
        JsonNode spec = mapper.readTree(get("/api-docs").body());
        assertEquals("Stellar Foundry API", spec.at("/info/title").asText());
        assertEquals("/", spec.at("/servers/0/url").asText());
        assertEquals(2, spec.get("paths").size(), spec.get("paths").toString());
        assertTrue(spec.at("/paths/~1api~1v1~1solarsystem/post").has("security"));
        assertFalse(spec.at("/paths/~1api~1v1~1solarsystem/get").has("security"));
        assertEquals("X-Api-Key", spec.at("/components/securitySchemes/ApiKey/name").asText());
    }
}
