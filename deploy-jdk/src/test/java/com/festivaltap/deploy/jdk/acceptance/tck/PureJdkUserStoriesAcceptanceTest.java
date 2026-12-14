package com.festivaltap.deploy.jdk.acceptance.tck;

import com.festivaltap.deploy.jdk.api.config.AssemblyConfig;
import com.festivaltap.deploy.jdk.impl.config.JdkConfig;
import com.festivaltap.deploy.jdk.impl.factory.JdkHttpServerLifecycle;
import com.festivaltap.deploy.jdk.impl.factory.PureJdkAppFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Locale;

/**
 * TCK acceptance test executing non-authentication {@code test-us-*.sh} scripts
 * from the scanned {@code user-stories} acceptance directory against the
 * pure-JDK server assembly ({@link PureJdkAppFactory}).
 *
 * <p><strong>What happens during execution:</strong> Allocates a free local TCP
 * port, starts a fresh {@link com.festivaltap.deploy.jdk.impl.factory.JdkHttpServerLifecycle}
 * via {@link PureJdkAppFactory} with in-memory persistence and no AWS
 * dependencies, waits for endpoint readiness, and runs matching scripts
 * sequentially via {@link ProcessBuilder} with {@code BASE_URL}, {@code PORT},
 * {@code ADMIN_USER}, and {@code ADMIN_PASS} injected before stopping the
 * server.</p>
 *
 * <p><strong>Excluded test cases:</strong> Scripts that test authentication or
 * unauthorized access enforcement (such as expecting HTTP {@code 401} on
 * protected endpoints) are excluded here via {@link #acceptScript(java.nio.file.Path)}
 * because {@link PureJdkAppFactory} wires the HTTP server without
 * authentication filters. Those authentication scenarios are verified against
 * {@link com.festivaltap.deploy.jdk.impl.factory.AuthorizedJdkHttpServerLifecycle}
 * in {@link AuthorizedJdkUserStoriesAcceptanceTest}.</p>
 */
class PureJdkUserStoriesAcceptanceTest extends AbstractUserStoriesAcceptanceTck {

    @Override
    protected RunningTarget startTarget() {
        int port = allocateFreePort();
        String adminUser = resolveEnvOrDefault("ADMIN_USER", AssemblyConfig.DEFAULT_ADMIN_USER);
        String adminPass = resolveEnvOrDefault("ADMIN_PASS", AssemblyConfig.DEFAULT_ADMIN_PASS);
        JdkConfig config = new JdkConfig(port, adminUser, adminPass, Clock.systemUTC());

        JdkHttpServerLifecycle lifecycle = new PureJdkAppFactory(config).assemble(config);
        lifecycle.start();

        URI baseUrl = URI.create("http://127.0.0.1:" + lifecycle.port() + "/api/v1");
        return new RunningTarget(baseUrl, lifecycle.port(), adminUser, adminPass, lifecycle);
    }

    @Override
    protected boolean acceptScript(Path script) {
        return !requiresAuthEnforcement(script);
    }

    private static boolean requiresAuthEnforcement(Path script) {
        try {
            String content = Files.readString(script, StandardCharsets.UTF_8)
                    .toLowerCase(Locale.ROOT);
            return content.contains("401")
                    || content.contains("authentication")
                    || content.contains("unauthorized");
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to inspect acceptance script " + script, e);
        }
    }

    private static String resolveEnvOrDefault(String name, String fallback) {
        String value = System.getenv(name);
        return (value != null && !value.isBlank()) ? value : fallback;
    }
}