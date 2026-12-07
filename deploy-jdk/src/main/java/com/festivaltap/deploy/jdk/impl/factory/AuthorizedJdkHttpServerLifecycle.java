package com.festivaltap.deploy.jdk.impl.factory;

import com.festival.tap.ingress.TapHttpServer;
import com.festivaltap.deploy.jdk.api.factory.AppFactory;
import com.festivaltap.deploy.jdk.api.health.HealthCheckController;
import com.festivaltap.deploy.jdk.api.health.HealthStatus;
import com.festivaltap.deploy.jdk.api.security.AuthDecision;
import com.festivaltap.deploy.jdk.api.security.BasicAuthFilter;
import com.festivaltap.deploy.jdk.impl.config.JdkConfig;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Implémentation autorisée de {@link JdkHttpServerLifecycle} plaçant une passerelle
 * avec {@link BasicAuthFilter} sur le port public configuré devant un
 * {@link TapHttpServer} assemblé via {@link PureJdkAppFactory}.
 *
 * <p>Réutilise {@link PureJdkAppFactory} pour la persistance, le cœur métier et
 * l'ingress sans dupliquer la logique applicative ni modifier l'assemblage non
 * sécurisé.</p>
 *
 * @since 1.0.0
 */
public final class AuthorizedJdkHttpServerLifecycle implements JdkHttpServerLifecycle {

    private static final Set<String> HOP_BY_HOP_HEADERS = Set.of(
            "connection",
            "keep-alive",
            "proxy-authenticate",
            "proxy-authorization",
            "te",
            "trailers",
            "transfer-encoding",
            "upgrade"
    );

    private static final Set<String> REQUEST_RESTRICTED_HEADERS = Set.of(
            "host",
            "content-length",
            "expect"
    );

    private final JdkConfig config;
    private final BasicAuthFilter authFilter;
    private final TapHttpServer backendServer;
    private final HttpServer frontServer;
    private final ExecutorService frontExecutor;
    private final HttpClient httpClient;
    private final HealthCheckController healthCheckController;
    private final AtomicBoolean started = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);

    /**
     * Crée une assemblée HTTP pure-JDK sécurisée à partir d'une {@link JdkConfig}.
     *
     * @param config configuration runtime (port, identifiants admin, horloge)
     */
    public AuthorizedJdkHttpServerLifecycle(JdkConfig config) {
        this(config, new PureJdkAppFactory(AppFactory.requireNonNullConfig(config, "config")));
    }

    /**
     * Crée une assemblée HTTP pure-JDK sécurisée en déléguant la création des
     * composants à la {@link PureJdkAppFactory} fournie.
     *
     * @param config  configuration runtime exposée publiquement
     * @param factory fabrique pure-JDK utilisée pour assembler les composants internes
     */
    public AuthorizedJdkHttpServerLifecycle(JdkConfig config, PureJdkAppFactory factory) {
        this.config = AppFactory.requireNonNullConfig(config, "config");
        PureJdkAppFactory nonNullFactory = Objects.requireNonNull(factory, "factory must not be null");
        this.authFilter = BasicAuthFilter.fromConfig(this.config);

        int internalPort = allocateFreePort(this.config.port());
        JdkConfig internalConfig = new JdkConfig(
                internalPort,
                this.config.adminUser(),
                this.config.adminPass(),
                this.config.clock()
        );
        AppFactory.PersistenceComponents persistence = nonNullFactory.createPersistence(internalConfig);
        AppFactory.CoreComponents core = nonNullFactory.createCore(internalConfig, persistence);
        AppFactory.IngressComponents ingress = nonNullFactory.createIngress(internalConfig, core);
        if (!(ingress instanceof PureJdkAppFactory.JdkIngressComponents jdkIngress)) {
            throw new IllegalArgumentException(
                    "Expected PureJdkAppFactory.JdkIngressComponents, got: " + ingress.getClass().getName()
            );
        }
        this.backendServer = Objects.requireNonNull(jdkIngress.httpServer(), "httpServer must not be null");

        this.frontExecutor = Executors.newVirtualThreadPerTaskExecutor();
        try {
            this.frontServer = HttpServer.create(new InetSocketAddress(this.config.port()), 0);
            this.frontServer.setExecutor(this.frontExecutor);
            this.frontServer.createContext("/", this::handleExchange);
        } catch (IOException e) {
            this.frontExecutor.shutdownNow();
            throw new UncheckedIOException("Failed to create authorized front HTTP server", e);
        }

        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();

        this.healthCheckController = () -> (isHealthy() && backendServer.port() > 0)
                ? HealthStatus.up()
                : HealthStatus.down();
    }

    @Override
    public void start() {
        if (closed.get()) {
            throw new IllegalStateException("Cannot start a closed AuthorizedJdkHttpServerLifecycle");
        }
        if (started.compareAndSet(false, true)) {
            backendServer.start();
            try {
                frontServer.start();
            } catch (RuntimeException e) {
                backendServer.stop();
                started.set(false);
                throw e;
            }
        }
    }

    @Override
    public int port() {
        int bound = frontServer.getAddress().getPort();
        return bound > 0 ? bound : config.port();
    }

    @Override
    public boolean isHealthy() {
        return started.get() && !closed.get();
    }

    /**
     * Évalue l'état de santé courant de cette assemblée sécurisée.
     */
    public HealthStatus healthStatus() {
        return healthCheckController.check();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            frontServer.stop(0);
            frontExecutor.shutdown();
            backendServer.stop();
        }
    }

    private void handleExchange(HttpExchange exchange) throws IOException {
        try (exchange) {
            applyCorsHeaders(exchange.getResponseHeaders());

            String method = exchange.getRequestMethod();
            URI requestUri = exchange.getRequestURI();
            String path = requestUri != null && requestUri.getPath() != null ? requestUri.getPath() : "/";
            String authHeader = exchange.getRequestHeaders().getFirst("Authorization");

            AuthDecision decision = authFilter.evaluate(method, path, authHeader);
            if (!decision.allowed()) {
                if (decision.wwwAuthenticate() != null && !decision.wwwAuthenticate().isBlank()) {
                    exchange.getResponseHeaders().set("WWW-Authenticate", decision.wwwAuthenticate());
                }
                sendJsonError(exchange, decision.statusCode(), decision.reason());
                return;
            }

            if ("OPTIONS".equalsIgnoreCase(method)) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }

            forwardToBackend(exchange, method, requestUri);
        }
    }

    private void forwardToBackend(HttpExchange exchange, String method, URI requestUri) throws IOException {
        String rawPath = requestUri != null && requestUri.getRawPath() != null ? requestUri.getRawPath() : "/";
        String rawQuery = requestUri != null ? requestUri.getRawQuery() : null;
        String targetUriString = backendServer.baseUri().toString().replaceAll("/+$", "")
                + rawPath
                + (rawQuery != null && !rawQuery.isEmpty() ? "?" + rawQuery : "");

        byte[] requestBody = readAllBytes(exchange.getRequestBody());
        HttpRequest.BodyPublisher bodyPublisher = hasRequestBody(method, requestBody.length)
                ? HttpRequest.BodyPublishers.ofByteArray(requestBody)
                : HttpRequest.BodyPublishers.noBody();

        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                .uri(URI.create(targetUriString))
                .timeout(Duration.ofSeconds(10))
                .method(method, bodyPublisher);

        for (Map.Entry<String, List<String>> entry : exchange.getRequestHeaders().entrySet()) {
            String headerName = entry.getKey();
            if (headerName == null) {
                continue;
            }
            String lower = headerName.toLowerCase(Locale.ROOT);
            if (HOP_BY_HOP_HEADERS.contains(lower) || REQUEST_RESTRICTED_HEADERS.contains(lower)) {
                continue;
            }
            for (String value : entry.getValue()) {
                if (value != null) {
                    requestBuilder.header(headerName, value);
                }
            }
        }

        HttpResponse<byte[]> upstreamResponse;
        try {
            upstreamResponse = httpClient.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            sendJsonError(exchange, 502, "Interrupted while forwarding request to backend");
            return;
        } catch (IOException e) {
            sendJsonError(exchange, 502, "Failed to reach backend server: " + e.getMessage());
            return;
        }

        Headers responseHeaders = exchange.getResponseHeaders();
        for (Map.Entry<String, List<String>> entry : upstreamResponse.headers().map().entrySet()) {
            String name = entry.getKey();
            if (name == null) {
                continue;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            if (HOP_BY_HOP_HEADERS.contains(lower) || "content-length".equals(lower)) {
                continue;
            }
            for (String value : entry.getValue()) {
                if (value != null) {
                    responseHeaders.add(name, value);
                }
            }
        }

        byte[] responseBody = upstreamResponse.body();
        int statusCode = upstreamResponse.statusCode();
        if (responseBody == null || responseBody.length == 0 || statusCode == 204) {
            exchange.sendResponseHeaders(statusCode, -1);
        } else {
            exchange.sendResponseHeaders(statusCode, responseBody.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(responseBody);
            }
        }
    }

    private static void applyCorsHeaders(Headers headers) {
        headers.set("Access-Control-Allow-Origin", "*");
        headers.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Authorization, Content-Type, X-Festival-Pass");
    }

    private static int allocateFreePort(int excludedPort) {
        for (int attempt = 0; attempt < 10; attempt++) {
            try (ServerSocket socket = new ServerSocket(0)) {
                socket.setReuseAddress(true);
                int candidate = socket.getLocalPort();
                if (candidate > 0 && candidate != excludedPort) {
                    return candidate;
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to allocate ephemeral port for internal TapHttpServer", e);
            }
        }
        throw new IllegalStateException("Unable to allocate distinct ephemeral port for internal TapHttpServer");
    }

    private static boolean hasRequestBody(String method, int length) {
        if (length == 0) {
            return false;
        }
        return switch (method.toUpperCase(Locale.ROOT)) {
            case "POST", "PUT", "PATCH", "DELETE" -> true;
            default -> false;
        };
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        if (in == null) {
            return new byte[0];
        }
        try (in) {
            return in.readAllBytes();
        }
    }

    private static void sendJsonError(HttpExchange exchange, int statusCode, String message) throws IOException {
        String safeMessage = (message == null ? "Unauthorized" : message)
                .replace("\\", "\\\\")
                .replace("\"", "\\\"");
        byte[] payload = ("{\"error\":\"" + safeMessage + "\"}").getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(statusCode, payload.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(payload);
        }
    }
}