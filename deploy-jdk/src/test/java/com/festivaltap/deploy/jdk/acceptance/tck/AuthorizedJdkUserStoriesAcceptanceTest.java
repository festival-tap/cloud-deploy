package com.festivaltap.deploy.jdk.acceptance.tck;

import com.festivaltap.deploy.jdk.api.config.AssemblyConfig;
import com.festivaltap.deploy.jdk.impl.config.JdkConfig;
import com.festivaltap.deploy.jdk.impl.factory.AuthorizedJdkHttpServerLifecycle;

import java.net.URI;
import java.time.Clock;

/**
 * TCK acceptance test executing the scanned {@code test-us-*.sh} acceptance
 * suite against the HTTP Basic-authenticated pure-JDK server assembly
 * ({@link AuthorizedJdkHttpServerLifecycle}).
 *
 * <p><strong>What happens during execution:</strong> Allocates a free local TCP
 * port, resolves {@code ADMIN_USER} and {@code ADMIN_PASS} from environment
 * variables (falling back to {@link AssemblyConfig#DEFAULT_ADMIN_USER} and
 * {@link AssemblyConfig#DEFAULT_ADMIN_PASS}), starts a fresh
 * {@link AuthorizedJdkHttpServerLifecycle} enforcing authentication and route
 * access rules, waits for readiness, and runs all discovered
 * {@code test-us-*.sh} scripts sequentially via {@link ProcessBuilder} with
 * {@code BASE_URL}, {@code PORT}, {@code ADMIN_USER}, and {@code ADMIN_PASS}
 * injected before shutting down the server.</p>
 *
 * <p><strong>Included test cases:</strong> Unlike
 * {@link PureJdkUserStoriesAcceptanceTest}, no acceptance scripts are excluded
 * here—both non-authentication flows and authentication / {@code 401}
 * enforcement scenarios from the scanned directory run against the protected
 * server instance.</p>
 */
class AuthorizedJdkUserStoriesAcceptanceTest extends AbstractUserStoriesAcceptanceTck {

    @Override
    protected RunningTarget startTarget() {
        int port = allocateFreePort();
        String adminUser = resolveEnvOrDefault("ADMIN_USER", AssemblyConfig.DEFAULT_ADMIN_USER);
        String adminPass = resolveEnvOrDefault("ADMIN_PASS", AssemblyConfig.DEFAULT_ADMIN_PASS);
        JdkConfig config = new JdkConfig(port, adminUser, adminPass, Clock.systemUTC());

        AuthorizedJdkHttpServerLifecycle lifecycle = new AuthorizedJdkHttpServerLifecycle(config);
        lifecycle.start();

        URI baseUrl = URI.create("http://127.0.0.1:" + lifecycle.port() + "/api/v1");
        return new RunningTarget(baseUrl, lifecycle.port(), adminUser, adminPass, lifecycle);
    }

    private static String resolveEnvOrDefault(String name, String fallback) {
        String value = System.getenv(name);
        return (value != null && !value.isBlank()) ? value : fallback;
    }
}