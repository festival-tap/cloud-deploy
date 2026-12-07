package com.festivaltap.deploy.jdk.api.security;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Determines whether an HTTP method and request path require administrator
 * authentication or are publicly accessible.
 *
 * @since 1.0.0
 */
@FunctionalInterface
public interface RouteAccessPolicy {

    Pattern PUBLIC_STATUS_PATH = Pattern.compile("^/api/v1/dispenser/[^/]+/status/?$");
    Pattern PUBLIC_LIST_PATH = Pattern.compile("^/api/v1/dispenser/?$");

    /**
     * Returns {@code true} if the request requires administrator authentication.
     */
    boolean requiresAdminAuth(String method, String path);

    /**
     * Default Festival Tap access policy:
     * <ul>
     *   <li>Public: {@code OPTIONS *}, {@code GET /health}, {@code GET /api/v1/dispenser},
     *       and {@code PUT /api/v1/dispenser/{id}/status}</li>
     *   <li>Protected: {@code POST /api/v1/dispenser}, {@code GET /api/v1/dispenser/{id}/spending},
     *       and all other endpoints</li>
     * </ul>
     */
    static RouteAccessPolicy festivalTapDefault() {
        return (rawMethod, rawPath) -> {
            String method = Objects.requireNonNull(rawMethod, "method must not be null")
                    .trim()
                    .toUpperCase(Locale.ROOT);
            String path = normalizePath(Objects.requireNonNull(rawPath, "path must not be null"));

            if ("OPTIONS".equals(method)) {
                return false;
            }
            if ("GET".equals(method) && "/health".equals(path)) {
                return false;
            }
            if ("GET".equals(method) && PUBLIC_LIST_PATH.matcher(path).matches()) {
                return false;
            }
            if ("PUT".equals(method) && PUBLIC_STATUS_PATH.matcher(path).matches()) {
                return false;
            }
            return true;
        };
    }

    private static String normalizePath(String rawPath) {
        int queryIdx = rawPath.indexOf('?');
        String withoutQuery = queryIdx >= 0 ? rawPath.substring(0, queryIdx) : rawPath;
        return withoutQuery.isEmpty() ? "/" : withoutQuery;
    }
}