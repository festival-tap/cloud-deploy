package com.festivaltap.deploy.jdk;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/**
 * Standalone pure-JDK entry point and HTTP server runner for the Festival Tap
 * {@code deploy-jdk} assembly.
 *
 * <p>Starts a lightweight local {@link HttpServer} bound to {@code 127.0.0.1}
 * using only the standard JDK ({@code jdk.httpserver}), exposing a JSON health
 * check at {@code /health} without pulling in AWS SDK or external cloud
 * dependencies.
 *
 * <h2>Configuration &amp; Lifecycle</h2>
 * <ul>
 *   <li><strong>Port Resolution:</strong> Reads {@code server.port} first, then
 *       {@code app.port}, defaulting to {@code 8080} when neither system
 *       property is set.</li>
 *   <li><strong>Harness Integration:</strong> Launched by
 *       {@code scripts/run-jdk-acceptance.sh} on an ephemeral port, polled via
 *       {@code /health} until ready, and terminated cleanly on process exit.</li>
 * </ul>
 *
 * @since 0.1.0
 */
public final class JdkBackendMain {

    /**
     * Prevents external instantiation of this entry-point utility class.
     */
    private JdkBackendMain() {
    }

    /**
     * Starts the local pure-JDK HTTP server and registers the {@code /health}
     * endpoint.
     *
     * <p>The bind port is resolved from {@code server.port}, falling back to
     * {@code app.port}, and finally to {@code 8080}. Responses to {@code /health}
     * return HTTP {@code 200} with {@code Content-Type: application/json} and
     * payload {@code {"status":"UP"}}.
     *
     * @param args command-line arguments passed by the launcher (currently
     *             unused; configuration is read from JVM system properties)
     * @throws IOException if creating or binding the {@link HttpServer} socket
     *                     fails
     */
    public static void main(String[] args) throws IOException {
        int port = Integer.getInteger("server.port", Integer.getInteger("app.port", 8080));
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/health", exchange -> {
            byte[] body = "{\"status\":\"UP\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.setExecutor(null);
        server.start();
    }
}