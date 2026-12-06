package com.festivaltap.deploy.jdk.app.factory.httpserver;

import com.festivaltap.deploy.jdk.app.factory.assembley.AppAssembly;

/**
 * Lifecycle contract for a pure-JDK HTTP server {@link AppAssembly} (such as
 * a local {@code com.sun.net.httpserver.HttpServer} assembly running on a
 * configured or ephemeral TCP port).
 *
 * <p>Implementations manage socket binding, startup readiness, and clean
 * shutdown through {@link AutoCloseable}, exposing {@link #isHealthy()} so
 * callers and test harnesses can verify readiness before and after
 * {@link #start()} and {@link #close()}.
 *
 * <h2>Usage Example</h2>
 * <pre>{@code
 * JdkConfig config = JdkConfig.forPort(8080);
 * AppFactory<JdkConfig, JdkHttpAssembly> factory = new PureJdkAppFactory(config);
 *
 * try (JdkHttpAssembly assembly = factory.assemble()) {
 *     assembly.start();
 *     if (assembly.isHealthy()) {
 *         int boundPort = assembly.port();
 *         // Send HTTP requests against http://localhost:<boundPort>/health
 *     }
 * }
 * }</pre>
 *
 * <h2>Idempotent Shutdown</h2>
 * <p>Calling {@link #close()} multiple times or inside a try-with-resources
 * block should be safe and idempotent so health state transitions cleanly to
 * {@code false} and underlying server resources are released once.
 *
 * @since 1.0.0
 */
public interface JdkHttpServerLifecycle extends AppAssembly, AutoCloseable {

    /**
     * Binds the HTTP server socket and starts accepting incoming requests.
     */
    void start();

    /**
     * Returns the TCP port number associated with this HTTP assembly.
     */
    int port();

    /**
     * Reports whether the HTTP assembly has started and has not yet been closed.
     */
    boolean isHealthy();

    /**
     * Stops the HTTP server and releases associated resources.
     */
    @Override
    void close();
}