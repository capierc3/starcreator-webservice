package com.brickroad.starcreator_webservice.config;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * A valid X-Api-Key gives unlimited access. Everyone else gets a daily allowance per IP
 * and cannot call {@link RequiresApiKey} endpoints.
 */
@Component
public class ApiAccessInterceptor implements HandlerInterceptor {

    static final String API_KEY_HEADER = "X-Api-Key";

    private static final Logger log = LoggerFactory.getLogger(ApiAccessInterceptor.class);

    private final String apiKey;
    private final DailyRateLimiter rateLimiter;

    public ApiAccessInterceptor(@Value("${app.api-key:}") String apiKey, DailyRateLimiter rateLimiter) {
        this.apiKey = apiKey;
        this.rateLimiter = rateLimiter;
        if (apiKey.isBlank()) {
            log.warn("No API key configured: protected endpoints will reject every request");
        }
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        // Error dispatches re-enter here and must not be counted twice
        if (CorsUtils.isPreFlightRequest(request)
                || request.getDispatcherType() != DispatcherType.REQUEST
                || hasValidKey(request)) {
            return true;
        }

        // Counted before the key check, so wrong guesses use up the allowance too
        int remaining = rateLimiter.tryConsume(request.getRemoteAddr());
        response.setHeader("X-RateLimit-Limit", String.valueOf(rateLimiter.getDailyLimit()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(Math.max(remaining, 0)));
        if (remaining == 0) {
            log.info("Daily request limit reached by {}", request.getRemoteAddr());
        }
        if (remaining < 0) {
            response.setHeader("Retry-After", String.valueOf(rateLimiter.secondsUntilReset()));
            return reject(response, 429, "Daily request limit reached. It resets at midnight UTC.");
        }

        if (handler instanceof HandlerMethod method && method.hasMethodAnnotation(RequiresApiKey.class)) {
            return reject(response, 401, "This endpoint needs a valid " + API_KEY_HEADER + " header.");
        }
        return true;
    }

    private boolean hasValidKey(HttpServletRequest request) {
        String provided = request.getHeader(API_KEY_HEADER);
        return provided != null && !apiKey.isBlank() && MessageDigest.isEqual(
                provided.getBytes(StandardCharsets.UTF_8), apiKey.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean reject(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"status\":\"error\",\"message\":\"" + message + "\"}");
        return false;
    }
}
