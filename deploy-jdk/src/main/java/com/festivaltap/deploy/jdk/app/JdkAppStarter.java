package com.festivaltap.deploy.jdk.app;

import com.festivaltap.deploy.jdk.app.config.AssemblyConfig;
import com.festivaltap.deploy.jdk.app.config.JdkConfig;
import com.festivaltap.deploy.jdk.app.factory.assembley.AppFactory;
import com.festivaltap.deploy.jdk.app.factory.httpserver.JdkHttpServerLifecycle;
import com.festivaltap.deploy.jdk.app.factory.assembley.PureJdkAppFactory;

import java.util.Objects;
import java.util.concurrent.CountDownLatch;

/**
 * Runnable entry point that starts a pure-JDK Festival Tap HTTP assembly
 * and keeps it running until a shutdown signal or close occurs.
 *
 * <h2>Why This Exists</h2>
 * <p>During local development and interactive smoke testing, wiring a
 * {@link PureJdkAppFactory} and starting a {@link JdkHttpServerLifecycle} inside a
 * short-lived unit test exits as soon as the test finishes. {@code JdkAppStarter}
 * provides a long-lived process lifecycle with a JVM shutdown hook so you can
 * launch the server from a terminal or IDE and exercise endpoints with
 * {@code curl} or an HTTP client.
 *
 * <h2>Spinning Up the Application</h2>
 * <p>Launch {@link #main(String[])} with an optional port argument (otherwise
 * {@code APP_PORT} or {@link JdkConfig#DEFAULT_PORT} is used), then probe the
 * running server over HTTP:
 * <pre>{@code
 * # 1. Start on port 8080 from the command line:
 * java --module-path deploy-jdk/target/classes:ports/target/classes:core/target/classes:persistence-jdk/target/classes:api-contract/target/classes:ingress-jdk/target/classes \
 *   -m com.festivaltap.deploy.jdk/com.festivaltap.deploy.jdk.app.JdkAppStarter 8080
 *
 * # 2. Verify endpoints from another console with curl:
 * curl -i http://localhost:8080/health
 * }</pre>
 *
 * <p>You can also spin it up directly from Java code:
 * <pre>{@code
 * JdkConfig config = JdkConfig.forPort(8080);
 * AppFactory<JdkConfig, JdkHttpAssembly> factory = new PureJdkAppFactory(config);
 * JdkAppStarter.startAndAwait(factory, config);
 * }</pre>
 *
 * <h2>Methods</h2>
 * <ul>
 *   <li>{@link #main(String[])} — resolves configuration from CLI arguments or
 *       environment variables, constructs a {@link PureJdkAppFactory}, and
 *       delegates to {@link #startAndAwait(AppFactory, JdkConfig)}.</li>
 *   <li>{@link #startAndAwait(AppFactory, JdkConfig)} — assembles and starts a
 *       {@link JdkHttpServerLifecycle}, registers a shutdown hook to close it cleanly on
 *       JVM termination, and blocks the current thread until shutdown completes.</li>
 * </ul>
 *
 * @since 1.0.0
 */
public final class JdkAppStarter {

    private JdkAppStarter() {
    }

    /**
     * Launches the pure-JDK Festival Tap HTTP server and awaits shutdown.
     *
     * @param args optional CLI arguments; {@code args[0]} may specify the TCP port
     * @throws Exception if assembly fails or the waiting thread is interrupted
     */
    public static void main(String[] args) throws Exception {
        JdkConfig config = resolveConfig(args);
        AppFactory<JdkConfig, JdkHttpServerLifecycle> factory = new PureJdkAppFactory(config);
        startAndAwait(factory, config);
    }

    /**
     * Assembles and starts a {@link JdkHttpServerLifecycle} using the given factory and
     * configuration, registering a shutdown hook and blocking until closed.
     *
     * @param factory factory used to assemble the {@link JdkHttpServerLifecycle}
     * @param config runtime configuration passed to {@link AppFactory#assemble(AssemblyConfig)}
     * @throws InterruptedException if waiting for shutdown is interrupted
     */
    public static void startAndAwait(
            AppFactory<JdkConfig, JdkHttpServerLifecycle> factory,
            JdkConfig config
    ) throws InterruptedException {
        Objects.requireNonNull(factory, "factory must not be null");
        Objects.requireNonNull(config, "config must not be null");

        CountDownLatch shutdownLatch = new CountDownLatch(1);

        try (JdkHttpServerLifecycle assembly = factory.assemble(config)) {
            Runtime.getRuntime().addShutdownHook(Thread.ofPlatform()
                    .name("jdk-app-shutdown")
                    .unstarted(() -> {
                        assembly.close();
                        shutdownLatch.countDown();
                    }));

            assembly.start();
            System.out.printf(
                    "Festival Tap JDK assembly listening on port %d (healthy=%s). Press Ctrl+C to stop.%n",
                    assembly.port(),
                    assembly.isHealthy()
            );
            shutdownLatch.await();
        }
    }

    private static JdkConfig resolveConfig(String[] args) {
        int port = JdkConfig.DEFAULT_PORT;
        if (args != null && args.length > 0 && !args[0].isBlank()) {
            port = Integer.parseInt(args[0]);
        } else {
            String envPort = System.getenv("APP_PORT");
            if (envPort != null && !envPort.isBlank()) {
                port = Integer.parseInt(envPort);
            }
        }
        return JdkConfig.forPort(port);
    }
}