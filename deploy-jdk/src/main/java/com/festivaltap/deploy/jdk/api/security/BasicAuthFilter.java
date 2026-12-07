package com.festivaltap.deploy.jdk.api.security;

import com.festivaltap.deploy.jdk.api.config.AssemblyConfig;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Objects;

/**
 * HTTP Basic authentication evaluator for Festival Tap endpoints.
 *
 * @since 1.0.0
 */
public final class BasicAuthFilter {

    private static final String BASIC_PREFIX = "Basic ";

    private final byte[] expectedUserBytes;
    private final byte[] expectedPassBytes;
    private final RouteAccessPolicy policy;

    public BasicAuthFilter(String expectedUser, String expectedPass, RouteAccessPolicy policy) {
        Objects.requireNonNull(expectedUser, "expectedUser must not be null");
        Objects.requireNonNull(expectedPass, "expectedPass must not be null");
        this.expectedUserBytes = expectedUser.getBytes(StandardCharsets.UTF_8);
        this.expectedPassBytes = expectedPass.getBytes(StandardCharsets.UTF_8);
        this.policy = Objects.requireNonNull(policy, "policy must not be null");
    }

    public static BasicAuthFilter fromConfig(AssemblyConfig config) {
        Objects.requireNonNull(config, "config must not be null");
        return new BasicAuthFilter(
                config.adminUser(),
                config.adminPass(),
                RouteAccessPolicy.festivalTapDefault()
        );
    }

    public AuthDecision evaluate(String method, String path, String authorizationHeader) {
        if (!policy.requiresAdminAuth(method, path)) {
            return AuthDecision.allow();
        }
        if (authorizationHeader == null || !authorizationHeader.startsWith(BASIC_PREFIX)) {
            return AuthDecision.unauthorized("Missing Basic Authorization header");
        }

        String encoded = authorizationHeader.substring(BASIC_PREFIX.length()).trim();
        if (encoded.isEmpty()) {
            return AuthDecision.unauthorized("Empty Basic credentials");
        }

        final String decoded;
        try {
            byte[] decodedBytes = Base64.getDecoder().decode(encoded);
            decoded = new String(decodedBytes, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return AuthDecision.unauthorized("Malformed Base64 credentials");
        }

        int separatorIdx = decoded.indexOf(':');
        if (separatorIdx < 0) {
            return AuthDecision.unauthorized("Malformed username:password pair");
        }

        byte[] actualUserBytes = decoded.substring(0, separatorIdx).getBytes(StandardCharsets.UTF_8);
        byte[] actualPassBytes = decoded.substring(separatorIdx + 1).getBytes(StandardCharsets.UTF_8);

        boolean userMatches = MessageDigest.isEqual(expectedUserBytes, actualUserBytes);
        boolean passMatches = MessageDigest.isEqual(expectedPassBytes, actualPassBytes);

        return (userMatches && passMatches)
                ? AuthDecision.allow()
                : AuthDecision.unauthorized("Invalid administrator credentials");
    }
}