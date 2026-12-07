package com.festivaltap.deploy.jdk.api.security;

import com.festivaltap.deploy.jdk.impl.config.JdkConfig;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link BasicAuthFilter} verifying route access policy enforcement and HTTP Basic
 * authentication checks across public and admin-protected Festival Tap endpoints.
 *
 * <h2>Test Methods</h2>
 * <ul>
 *   <li>{@link #allowsPublicEndpointsWithoutCredentials()} — verifies that public health, tap list,
 *       tap status, and CORS preflight requests succeed without an {@code Authorization} header.</li>
 *   <li>{@link #rejectsProtectedEndpointsWithoutAuthorizationHeader()} — verifies that creating a
 *       dispenser and viewing spending reports return HTTP {@code 401} with a
 *       {@code WWW-Authenticate} challenge when credentials are missing.</li>
 *   <li>{@link #allowsProtectedEndpointsWithValidAdminCredentials()} — verifies that valid HTTP Basic
 *       administrator credentials grant access to protected endpoints.</li>
 *   <li>{@link #rejectsProtectedEndpointsWithInvalidOrMalformedCredentials()} — verifies that wrong
 *       credentials, non-Basic auth schemes, and malformed Base64 payloads are rejected with
 *       HTTP {@code 401}.</li>
 * </ul>
 *
 * @since 1.0.0
 */
class BasicAuthFilterTest {

    private final BasicAuthFilter filter = BasicAuthFilter.fromConfig(JdkConfig.defaults());

    /**
     * Asserts that public endpoints ({@code GET /health}, {@code GET /api/v1/dispenser},
     * {@code PUT /api/v1/dispenser/{id}/status}, and {@code OPTIONS} preflight requests) are allowed
     * without credentials.
     */
    @Test
    void allowsPublicEndpointsWithoutCredentials() {
        assertTrue(filter.evaluate("GET", "/health", null).allowed());
        assertTrue(filter.evaluate("GET", "/api/v1/dispenser", null).allowed());
        assertTrue(filter.evaluate("PUT", "/api/v1/dispenser/123/status", null).allowed());
        assertTrue(filter.evaluate("OPTIONS", "/api/v1/dispenser", null).allowed());
    }

    /**
     * Asserts that protected admin endpoints ({@code POST /api/v1/dispenser} and
     * {@code GET /api/v1/dispenser/{id}/spending}) deny requests missing an {@code Authorization}
     * header with HTTP {@code 401} and a {@code WWW-Authenticate} header.
     */
    @Test
    void rejectsProtectedEndpointsWithoutAuthorizationHeader() {
        AuthDecision createDecision = filter.evaluate("POST", "/api/v1/dispenser", null);
        assertFalse(createDecision.allowed());
        assertEquals(401, createDecision.statusCode());
        assertNotNull(createDecision.wwwAuthenticate());

        AuthDecision spendingDecision = filter.evaluate("GET", "/api/v1/dispenser/123/spending", null);
        assertFalse(spendingDecision.allowed());
        assertEquals(401, spendingDecision.statusCode());
    }

    /**
     * Asserts that valid HTTP Basic credentials matching the configured administrator account
     * ({@code admin:admax}) are allowed on protected endpoints.
     */
    @Test
    void allowsProtectedEndpointsWithValidAdminCredentials() {
        String validHeader = basicHeader("admin", "admax");

        assertTrue(filter.evaluate("POST", "/api/v1/dispenser", validHeader).allowed());
        assertTrue(filter.evaluate("GET", "/api/v1/dispenser/123/spending", validHeader).allowed());
    }

    /**
     * Asserts that invalid usernames/passwords, non-Basic schemes, and malformed Base64 headers
     * are rejected with HTTP {@code 401} on protected endpoints.
     */
    @Test
    void rejectsProtectedEndpointsWithInvalidOrMalformedCredentials() {
        assertEquals(401, filter.evaluate("POST", "/api/v1/dispenser", basicHeader("wrong", "wrong")).statusCode());
        assertEquals(401, filter.evaluate("GET", "/api/v1/dispenser/123/spending", basicHeader("admin", "wrong")).statusCode());
        assertEquals(401, filter.evaluate("POST", "/api/v1/dispenser", "Bearer token").statusCode());
        assertEquals(401, filter.evaluate("POST", "/api/v1/dispenser", "Basic !!!not-base64!!!").statusCode());
    }

    private static String basicHeader(String user, String pass) {
        String raw = user + ":" + pass;
        return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }
}