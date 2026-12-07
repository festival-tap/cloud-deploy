package com.festivaltap.deploy.jdk.impl.factory;

import com.festivaltap.deploy.jdk.api.config.AssemblyConfig;
import com.festivaltap.deploy.jdk.impl.config.JdkConfig;

import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;

/**
 * Runnable entry point that starts a pure-JDK Festival Tap HTTP assembly with
 * HTTP Basic authorization enabled for admin-protected endpoints.
 *
 * <p>Resolves TCP port from {@code args[0]} or {@code APP_PORT} (defaulting to
 * {@link JdkConfig#DEFAULT_PORT}), and administrator credentials from {@code ADMIN_USER}
 * and {@code ADMIN_PASS} (defaulting to {@link AssemblyConfig#DEFAULT_ADMIN_USER} and
 * {@link AssemblyConfig#DEFAULT_ADMIN_PASS}).</p>
 *
 * @since 1.0.0
 */
public final class AuthJdkAppStarter {

    private AuthJdkAppStarter() {
    }

    /**
     * Launches the authorized pure-JDK Festival Tap HTTP server and awaits shutdown.
     *
     * @param args optional CLI arguments; {@code args[0]} may specify the TCP port
     * @throws Exception if startup fails or the waiting thread is interrupted
     */
    public static void main(String[] args) throws Exception {
        JdkConfig config = resolveConfig(args);
        startAndAwait(config);
    }

    /**
     * Starts an {@link AuthorizedJdkHttpServerLifecycle} for the given configuration,
     * registers a JVM shutdown hook, and blocks until shutdown completes.
     *
     * @param config authorized runtime configuration
     * @throws InterruptedException if waiting for shutdown is interrupted
     */
    public static void startAndAwait(JdkConfig config) throws InterruptedException {
        Objects.requireNonNull(config, "config must not be null");

        CountDownLatch shutdownLatch = new CountDownLatch(1);

        try (AuthorizedJdkHttpServerLifecycle assembly = new AuthorizedJdkHttpServerLifecycle(config)) {
            Runtime.getRuntime().addShutdownHook(Thread.ofPlatform()
                    .name("auth-jdk-app-shutdown")
                    .unstarted(() -> {
                        assembly.close();
                        shutdownLatch.countDown();
                    }));

            assembly.start();
            System.out.printf(
                    "Festival Tap Authorized JDK assembly listening on port %d (healthy=%s, adminUser=%s). Press Ctrl+C to stop.%n",
                    assembly.port(),
                    assembly.isHealthy(),
                    config.adminUser()
            );
            shutdownLatch.await();
        }
    }

    static JdkConfig resolveConfig(String[] args) {
        int port = resolvePort(args);
        String adminUser = resolveEnvOrDefault("ADMIN_USER", AssemblyConfig.DEFAULT_ADMIN_USER);
        String adminPass = resolveEnvOrDefault("ADMIN_PASS", AssemblyConfig.DEFAULT_ADMIN_PASS);
        return new JdkConfig(port, adminUser, adminPass, Clock.systemUTC());
    }

    private static int resolvePort(String[] args) {
        if (args != null && args.length > 0 && !args[0].isBlank()) {
            return Integer.parseInt(args[0].trim());
        }
        String envPort = System.getenv("APP_PORT");
        if (envPort != null && !envPort.isBlank()) {
            return Integer.parseInt(envPort.trim());
        }
        return JdkConfig.DEFAULT_PORT;
    }

    private static String resolveEnvOrDefault(String envName, String defaultValue) {
        String value = System.getenv(envName);
        return (value != null && !value.isBlank()) ? value : defaultValue;
    }
}