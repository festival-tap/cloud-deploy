package com.festivaltap.deploy.jdk.api.security;

import java.util.Objects;

/**
 * Immutable authorization outcome for an incoming HTTP request.
 *
 * @param allowed          {@code true} if the request may proceed
 * @param statusCode       HTTP status code when denied (e.g. {@code 401}), or {@code 200} when allowed
 * @param wwwAuthenticate  optional {@code WWW-Authenticate} header value when denied
 * @param reason           human-readable explanation when denied
 * @since 1.0.0
 */
public record AuthDecision(
        boolean allowed,
        int statusCode,
        String wwwAuthenticate,
        String reason
) {
    public static final String DEFAULT_REALM_HEADER = "Basic realm=\"Festival Tap\"";

    public static AuthDecision allow() {
        return new AuthDecision(true, 200, null, null);
    }

    public static AuthDecision unauthorized(String reason) {
        return new AuthDecision(
                false,
                401,
                DEFAULT_REALM_HEADER,
                Objects.requireNonNullElse(reason, "Unauthorized")
        );
    }
}