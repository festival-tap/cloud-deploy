package com.festivaltap.deploy.jdk.app.factory;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.festivaltap.deploy.jdk.app.config.JdkConfig;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.festivaltap.deploy.jdk.app.factory.assembley.PureJdkAppFactory;
import com.festivaltap.deploy.jdk.app.factory.httpserver.JdkHttpServerLifecycle;
import org.junit.jupiter.api.Test;

/**
 * Unit and integration tests for {@link PureJdkAppFactory} verifying composition of the pure-JDK
 * application assembly, runtime configuration guardrails, and lifecycle teardown.
 *
 * <h2>Assembly Composition &amp; Adapter Verification</h2>
 * <p>{@link PureJdkAppFactory} acts as the final composition provider for the pure-JDK deployment
 * target, wiring pure-JDK persistence adapters, core domain use cases, and pure-JDK HTTP ingress
 * into a {@link JdkHttpServerLifecycle} without AWS or cloud SDK dependencies. To verify that
 * {@link PureJdkAppFactory#assemble()} actually wires pure-JDK adapters rather than stubs or
 * cloud-backed implementations, verification is organized into three categories:</p>
 *
 * <ul>
 *   <li><strong>Explicit Adapter / Module Assertions:</strong> Inspects module/class/field/method
 *       metadata on the assembled {@link JdkHttpServerLifecycle} and active JPMS module layer to confirm
 *       pure-JDK modules/types are present and no AWS or cloud adapter types are wired.</li>
 *   <li><strong>Behavioral Proof Through the Wired Assembly:</strong> Starts the assembled
 *       {@link JdkHttpServerLifecycle} on an ephemeral port and drives real HTTP traffic via
 *       {@link HttpURLConnection} (from {@code java.base}, keeping {@code module-info.java} free of
 *       test-only {@code java.net.http} requirements) through its pure-JDK ingress and persistence
 *       pipeline to prove end-to-end wiring and state isolation.</li>
 *   <li><strong>Domain Workflow &amp; Reporting Checks:</strong> Exercises full business flows over
 *       HTTP against the wired assembly—creating a tap, opening and closing a tap, and producing a
 *       spending report—to verify that every domain use case and persistence adapter is wired and
 *       functional.</li>
 * </ul>
 *
 * @since 1.0.0
 */
class PureJdkAppFactoryTest {

    private static final List<String> FORBIDDEN_AWS_TYPE_PREFIXES = List.of(
            "software.amazon.",
            "com.amazonaws.",
            "com.festivaltap.persistence.aws",
            "com.festivaltap.deploy.aws"
    );

    private static final String API_V1_PREFIX = "/api/v1";
    private static final String DISPENSER_PATH = API_V1_PREFIX + "/dispenser";
    private static final String SAMPLE_CREATE_DISPENSER_JSON = """
            {"flow_volume": 0.064}
            """;

    private static final String OPEN_STATUS_VALUE = "open";
    private static final String CLOSE_STATUS_VALUE = "close";

    private record HttpResponse(int status, String body) {
    }

    // =========================================================================
    // Explicit Adapter / Module Assertions
    // =========================================================================

    @Test
    void wiresPureJdkModulesWithoutAwsAdapters() {
        Module testModule = PureJdkAppFactoryTest.class.getModule();
        if (testModule.isNamed()) {
            ModuleLayer layer = testModule.getLayer();
            assertNotNull(layer);
            assertTrue(
                    layer.findModule("com.festivaltap.deploy.jdk").isPresent(),
                    "Expected com.festivaltap.deploy.jdk module in layer"
            );
            assertTrue(
                    layer.findModule("com.festival.tap.core.domain").isPresent(),
                    "Expected com.festival.tap.core.domain module in layer"
            );
            assertTrue(
                    layer.findModule("com.festivaltap.persistence.jdk").isPresent(),
                    "Expected com.festivaltap.persistence.jdk module in layer"
            );
            assertTrue(
                    layer.findModule("com.festivaltap.ingress.jdk").isPresent(),
                    "Expected com.festivaltap.ingress.jdk module in layer"
            );
            assertFalse(
                    layer.findModule("com.festivaltap.persistence.aws").isPresent(),
                    "Did not expect com.festivaltap.persistence.aws module in pure-JDK layer"
            );
            assertFalse(
                    layer.findModule("com.festivaltap.deploy.aws").isPresent(),
                    "Did not expect com.festivaltap.deploy.aws module in pure-JDK layer"
            );
        }

        int port = findFreePort();
        try (JdkHttpServerLifecycle assembly = new PureJdkAppFactory(JdkConfig.forPort(port)).assemble()) {
            assertNotNull(assembly);
            String assemblyClassName = assembly.getClass().getName();
            assertFalse(
                    FORBIDDEN_AWS_TYPE_PREFIXES.stream().anyMatch(assemblyClassName::startsWith),
                    "Assembly class must not be an AWS type: " + assemblyClassName
            );
        }
    }

    @Test
    void exposesPureJdkAdapterTypesOrModulesOnAssembly() {
        int port = findFreePort();
        try (JdkHttpServerLifecycle assembly = new PureJdkAppFactory(JdkConfig.forPort(port)).assemble()) {
            List<String> inspectedDescriptors = collectAssemblyObjectGraphStrings(assembly);
            assertFalse(inspectedDescriptors.isEmpty());

            boolean hasAwsType = inspectedDescriptors.stream()
                    .anyMatch(descriptor -> FORBIDDEN_AWS_TYPE_PREFIXES.stream()
                            .anyMatch(descriptor::contains));
            assertFalse(
                    hasAwsType,
                    "Found forbidden AWS adapter/SDK reference in assembled graph: " + inspectedDescriptors
            );

            boolean mentionsPureJdkOrFestivalTap = inspectedDescriptors.stream()
                    .anyMatch(descriptor -> descriptor.contains("festivaltap")
                            || descriptor.contains("festival.tap")
                            || descriptor.contains("sugarcoatlabs")
                            || descriptor.contains("jdk")
                            || descriptor.contains("sun.net.httpserver"));
            assertTrue(
                    mentionsPureJdkOrFestivalTap,
                    "Expected pure-JDK or Festival Tap types/modules in assembled graph, got: "
                            + inspectedDescriptors
            );
        }
    }

    private static List<String> collectAssemblyObjectGraphStrings(Object root) {
        if (root == null) {
            return List.of();
        }
        Set<String> descriptors = new LinkedHashSet<>();
        Class<?> type = root.getClass();
        descriptors.add("class:" + type.getName());
        if (type.getModule() != null && type.getModule().getName() != null) {
            descriptors.add("module:" + type.getModule().getName());
        }
        for (Field field : type.getDeclaredFields()) {
            field.setAccessible(true);
            try {
                Object value = field.get(root);
                if (value != null) {
                    Class<?> valueType = value.getClass();
                    descriptors.add("field:" + field.getName() + "->" + valueType.getName());
                    if (valueType.getModule() != null && valueType.getModule().getName() != null) {
                        descriptors.add("fieldModule:" + field.getName() + "->" + valueType.getModule().getName());
                    }
                }
            } catch (IllegalAccessException ignored) {
                // Skip inaccessible fields under strict module boundaries
            }
        }
        return List.copyOf(descriptors);
    }

    // =========================================================================
    // Behavioral Proof Through the Wired Assembly
    // =========================================================================

    @Test
    void servesRequestsThroughWiredPureJdkAssembly() throws Exception {
        int port = findFreePort();
        JdkConfig config = JdkConfig.forPort(port);
        try (JdkHttpServerLifecycle assembly = new PureJdkAppFactory(config).assemble()) {
            startAssemblyIfSupported(assembly);

            HttpResponse response = sendRequest(
                    "http://localhost:" + assembly.port() + DISPENSER_PATH,
                    "GET",
                    null,
                    basicAuthHeader(config)
            );

            assertEquals(200, response.status(), "Expected 200 listing dispensers, got: " + response.body());
            assertTrue(response.body().trim().startsWith("["), "Expected JSON array body, got: " + response.body());
        }
    }

    @Test
    void isolatesStateAcrossSeparateJdkAssemblies() throws Exception {
        int portA = findFreePort();
        int portB = findFreePort();
        JdkConfig configA = JdkConfig.forPort(portA);
        JdkConfig configB = JdkConfig.forPort(portB);
        String basicAuthA = basicAuthHeader(configA);
        String basicAuthB = basicAuthHeader(configB);

        try (JdkHttpServerLifecycle assemblyA = new PureJdkAppFactory(configA).assemble();
             JdkHttpServerLifecycle assemblyB = new PureJdkAppFactory(configB).assemble()) {
            startAssemblyIfSupported(assemblyA);
            startAssemblyIfSupported(assemblyB);

            assertEquals(portA, assemblyA.port());
            assertEquals(portB, assemblyB.port());
            assertFalse(portA == portB);

            HttpResponse createdOnA = sendRequest(
                    "http://localhost:" + assemblyA.port() + DISPENSER_PATH,
                    "POST",
                    SAMPLE_CREATE_DISPENSER_JSON,
                    basicAuthA
            );
            assertEquals(201, createdOnA.status(), "Expected 201 creating dispenser on A: " + createdOnA.body());
            String idOnA = extractRequiredId(createdOnA.body());

            HttpResponse listOnA = sendRequest(
                    "http://localhost:" + assemblyA.port() + DISPENSER_PATH,
                    "GET",
                    null,
                    basicAuthA
            );
            HttpResponse listOnB = sendRequest(
                    "http://localhost:" + assemblyB.port() + DISPENSER_PATH,
                    "GET",
                    null,
                    basicAuthB
            );

            assertEquals(200, listOnA.status());
            assertEquals(200, listOnB.status());
            assertTrue(listOnA.body().contains(idOnA), "Expected dispenser on assemblyA: " + listOnA.body());
            assertFalse(listOnB.body().contains(idOnA), "Did not expect dispenser from A on assemblyB: " + listOnB.body());
        }
    }

    @Test
    void createsAssembledJdkHttpApplicationWithValidPort() {
        int port = findFreePort();
        JdkConfig config = JdkConfig.forPort(port);
        PureJdkAppFactory factory = new PureJdkAppFactory(config);

        JdkHttpServerLifecycle assembly = factory.assemble();

        assertNotNull(assembly);
        assertEquals(port, assembly.port());
        assertDoesNotThrow(assembly::close);
    }

    @Test
    void rejectsNullConfig() {
        assertThrows(NullPointerException.class, () -> new PureJdkAppFactory(null));
    }

    @Test
    void rejectsInvalidPort() {
        assertThrows(IllegalArgumentException.class, () -> JdkConfig.forPort(0));
        assertThrows(IllegalArgumentException.class, () -> JdkConfig.forPort(70_000));
    }

    @Test
    void closeIsIdempotentOnUnstartedAssembly() {
        int port = findFreePort();
        JdkConfig config = JdkConfig.forPort(port);
        PureJdkAppFactory factory = new PureJdkAppFactory(config);
        JdkHttpServerLifecycle assembly = factory.assemble();

        assertDoesNotThrow(() -> {
            assembly.close();
            assembly.close();
        });
    }

    // =========================================================================
    // Domain Workflow & Reporting Checks
    // =========================================================================

    @Test
    void createsOpensAndClosesTapThroughWiredAssembly() throws Exception {
        int port = findFreePort();
        JdkConfig config = JdkConfig.forPort(port);
        String basicAuth = basicAuthHeader(config);

        try (JdkHttpServerLifecycle assembly = new PureJdkAppFactory(config).assemble()) {
            startAssemblyIfSupported(assembly);
            String baseUrl = "http://localhost:" + assembly.port();

            HttpResponse createResponse = sendRequest(
                    baseUrl + DISPENSER_PATH,
                    "POST",
                    SAMPLE_CREATE_DISPENSER_JSON,
                    basicAuth
            );
            assertEquals(201, createResponse.status(), "Expected 201 creating dispenser: " + createResponse.body());

            String dispenserId = extractRequiredId(createResponse.body());
            String statusUrl = baseUrl + DISPENSER_PATH + "/" + dispenserId + "/status";
            String timestamp = Instant.now().toString();

            HttpResponse openResponse = sendRequest(
                    statusUrl,
                    "PUT",
                    statusPayload(OPEN_STATUS_VALUE, timestamp),
                    basicAuth
            );
            assertTrue(
                    openResponse.status() == 200 || openResponse.status() == 204,
                    "Expected 200/204 opening dispenser, got " + openResponse.status() + ": " + openResponse.body()
            );

            HttpResponse closeResponse = sendRequest(
                    statusUrl,
                    "PUT",
                    statusPayload(CLOSE_STATUS_VALUE, timestamp),
                    basicAuth
            );
            assertTrue(
                    closeResponse.status() == 200 || closeResponse.status() == 204,
                    "Expected 200/204 closing dispenser, got " + closeResponse.status() + ": " + closeResponse.body()
            );
        }
    }

    @Test
    void producesSpendingReportThroughWiredAssembly() throws Exception {
        int port = findFreePort();
        JdkConfig config = JdkConfig.forPort(port);
        String basicAuth = basicAuthHeader(config);

        try (JdkHttpServerLifecycle assembly = new PureJdkAppFactory(config).assemble()) {
            startAssemblyIfSupported(assembly);
            String baseUrl = "http://localhost:" + assembly.port();

            HttpResponse createResponse = sendRequest(
                    baseUrl + DISPENSER_PATH,
                    "POST",
                    SAMPLE_CREATE_DISPENSER_JSON,
                    basicAuth
            );
            assertEquals(201, createResponse.status(), "Expected 201 creating dispenser: " + createResponse.body());

            String dispenserId = extractRequiredId(createResponse.body());
            String statusUrl = baseUrl + DISPENSER_PATH + "/" + dispenserId + "/status";
            Instant openedAt = Instant.now().minusSeconds(10);
            Instant closedAt = Instant.now();

            HttpResponse openResponse = sendRequest(
                    statusUrl,
                    "PUT",
                    statusPayload(OPEN_STATUS_VALUE, openedAt.toString()),
                    basicAuth
            );
            assertTrue(openResponse.status() == 200 || openResponse.status() == 204);

            HttpResponse closeResponse = sendRequest(
                    statusUrl,
                    "PUT",
                    statusPayload(CLOSE_STATUS_VALUE, closedAt.toString()),
                    basicAuth
            );
            assertTrue(closeResponse.status() == 200 || closeResponse.status() == 204);

            HttpResponse reportResponse = sendRequest(
                    baseUrl + DISPENSER_PATH + "/" + dispenserId + "/spending",
                    "GET",
                    null,
                    basicAuth
            );

            assertEquals(200, reportResponse.status(), "Expected 200 from spending report: " + reportResponse.body());
            assertFalse(reportResponse.body().isBlank(), "Expected non-empty spending report payload");
            assertTrue(reportResponse.body().contains("\"amount\""), "Expected amount in spending report: " + reportResponse.body());
        }
    }

    private static String statusPayload(String status, String updatedAt) {
        return "{\"status\":\"" + status + "\",\"updated_at\":\"" + updatedAt + "\"}";
    }

    private static int findFreePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to allocate an ephemeral port for test", e);
        }
    }

    private static void startAssemblyIfSupported(JdkHttpServerLifecycle assembly) throws Exception {
        Optional<Method> startMethod = Arrays.stream(assembly.getClass().getMethods())
                .filter(method -> method.getName().equals("start") && method.getParameterCount() == 0)
                .findFirst();
        if (startMethod.isPresent()) {
            startMethod.get().invoke(assembly);
        }
    }

    private static String basicAuthHeader(JdkConfig config) {
        String credentials = config.adminUser() + ":" + config.adminPass();
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    private static String extractRequiredId(String json) {
        int idKeyIndex = json.indexOf("\"id\"");
        if (idKeyIndex >= 0) {
            int colonIndex = json.indexOf(':', idKeyIndex);
            int firstQuote = colonIndex >= 0 ? json.indexOf('"', colonIndex + 1) : -1;
            int secondQuote = firstQuote >= 0 ? json.indexOf('"', firstQuote + 1) : -1;
            if (firstQuote >= 0 && secondQuote > firstQuote) {
                String extracted = json.substring(firstQuote + 1, secondQuote).trim();
                if (!extracted.isEmpty()) {
                    return extracted;
                }
            }
        }
        throw new AssertionError("Missing non-empty \"id\" in response body: " + json);
    }

    private static HttpResponse sendRequest(
            String urlString,
            String method,
            String body,
            String authorizationHeader
    ) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create(urlString).toURL().openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(2_000);
        connection.setReadTimeout(2_000);
        if (authorizationHeader != null) {
            connection.setRequestProperty("Authorization", authorizationHeader);
        }
        if (body != null) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        try {
            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String responseBody = "";
            if (stream != null) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    responseBody = reader.lines().collect(Collectors.joining("\n"));
                }
            }
            return new HttpResponse(status, responseBody);
        } finally {
            connection.disconnect();
        }
    }
}