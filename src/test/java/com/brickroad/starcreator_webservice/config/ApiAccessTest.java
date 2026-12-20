package com.brickroad.starcreator_webservice.config;

import com.brickroad.starcreator_webservice.controller.CreationController;
import com.brickroad.starcreator_webservice.controller.ProbabilityReportController;
import com.brickroad.starcreator_webservice.entity.ud.StarSystem;
import com.brickroad.starcreator_webservice.service.CreationService;
import com.brickroad.starcreator_webservice.service.ProbabilityReportService;
import com.brickroad.starcreator_webservice.service.SystemPersistenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ApiAccessTest {

    private static final String SYSTEM = "/api/v1/solarsystem";
    private static final String REPORT = "/api/v1/system-probability-test";

    private final CreationService creation = mock(CreationService.class);
    private final SystemPersistenceService persistence = mock(SystemPersistenceService.class);
    private final ProbabilityReportService reports = mock(ProbabilityReportService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        when(creation.createStarSystem()).thenReturn(new StarSystem());
        when(persistence.saveSystem(any())).thenReturn(new StarSystem());
        mvc = build("secret");
    }

    private MockMvc build(String key) {
        return MockMvcBuilders
                .standaloneSetup(new CreationController(creation, persistence), new ProbabilityReportController(reports))
                .addInterceptors(new ApiAccessInterceptor(key, new DailyRateLimiter(2)))
                .build();
    }

    private static RequestPostProcessor from(String ip) {
        return (MockHttpServletRequest request) -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    @Test
    void anonymousRequestsAreLimitedPerIp() throws Exception {
        mvc.perform(get(SYSTEM).with(from("1.1.1.1"))).andExpect(status().isOk())
                .andExpect(header().string("X-RateLimit-Remaining", "1"));
        mvc.perform(get(SYSTEM).with(from("1.1.1.1"))).andExpect(status().isOk());
        mvc.perform(get(SYSTEM).with(from("1.1.1.1"))).andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
        mvc.perform(get(SYSTEM).with(from("2.2.2.2"))).andExpect(status().isOk());
    }

    @Test
    void validKeyIsNotLimited() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(get(SYSTEM).header("X-Api-Key", "secret")).andExpect(status().isOk());
        }
    }

    @Test
    void savingNeedsAValidKey() throws Exception {
        mvc.perform(post(SYSTEM)).andExpect(status().isUnauthorized());
        mvc.perform(post(SYSTEM).header("X-Api-Key", "wrong")).andExpect(status().isUnauthorized());
        verify(persistence, never()).saveSystem(any());
        mvc.perform(post(SYSTEM).header("X-Api-Key", "secret")).andExpect(status().isOk());
    }

    @Test
    void blankConfiguredKeyLocksProtectedEndpoints() throws Exception {
        build("").perform(post(SYSTEM).header("X-Api-Key", "")).andExpect(status().isUnauthorized());
    }

    @Test
    void reportNeedsKeyAndIsCapped() throws Exception {
        mvc.perform(report(10)).andExpect(status().isUnauthorized());
        mvc.perform(report(10_001).header("X-Api-Key", "secret")).andExpect(status().isBadRequest());
        verify(reports, never()).generateReportAsync(anyInt());
        mvc.perform(report(10_000).header("X-Api-Key", "secret")).andExpect(status().isOk());
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder report(int count) {
        return post(REPORT).contentType(MediaType.APPLICATION_JSON).content("{\"system_count\":" + count + "}");
    }

    @Test
    void ipv6AddressesInOneNetworkShareACount() {
        DailyRateLimiter limiter = new DailyRateLimiter(2);
        assertEquals(1, limiter.tryConsume("2001:db8:1:2::1"));
        assertEquals(0, limiter.tryConsume("2001:db8:1:2:ffff::9"));
        assertEquals(1, limiter.tryConsume("2001:db8:1:3::1"));
    }

    @Test
    void countResetsAtMidnightUtc() {
        Instant[] now = {Instant.parse("2026-01-01T23:59:00Z")};
        DailyRateLimiter limiter = new DailyRateLimiter(1, new Clock() {
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId zone) { return this; }
            public Instant instant() { return now[0]; }
        });
        assertEquals(0, limiter.tryConsume("1.1.1.1"));
        assertEquals(-1, limiter.tryConsume("1.1.1.1"));
        now[0] = Instant.parse("2026-01-02T00:00:00Z");
        assertEquals(0, limiter.tryConsume("1.1.1.1"));
    }
}
