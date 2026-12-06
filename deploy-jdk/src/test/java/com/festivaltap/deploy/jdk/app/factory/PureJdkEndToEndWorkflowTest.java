package com.festivaltap.deploy.jdk.app.factory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.festivaltap.deploy.jdk.app.config.JdkConfig;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.festivaltap.deploy.jdk.app.factory.assembley.PureJdkAppFactory;
import com.festivaltap.deploy.jdk.app.factory.httpserver.JdkHttpServerLifecycle;
import org.junit.jupiter.api.Test;

/**
 * End-to-end HTTP workflow test suite for the pure-JDK assembly
 * ({@code PureJdkAppFactory} + {@code DefaultJdkHttpAssembly} + {@code TapHttpServer} +
 * in-memory persistence), automating the live console {@code curl} verification flow
 * against {@code /api/v1} without requiring AWS or external services.
 *
 * <h2>Test Suite Overview</h2>
 * <p>Unlike unit tests that exercise domain logic or individual HTTP handlers in isolation,
 * this suite boots a real assembled JDK HTTP server on an ephemeral port ({@code port 0}
 * allocation via {@link java.net.ServerSocket}) and drives complete multi-step business
 * journeys over actual HTTP requests. Each test runs self-contained inside a
 * try-with-resources block so ports and server sockets are torn down cleanly after every
 * execution, making the suite deterministic in local IDEs, {@code mvn test}, and CI.</p>
 *
 * <h2>Console {@code curl} Analogy</h2>
 * <p>Manually, the pure-JDK assembly is built, installed into the local Maven repository,
 * started via {@code run-jdk-app.sh}, and exercised from the shell as follows:</p>
 * <pre>{@code
 * mvn -f deploy-jdk/pom.xml clean install -DskipTests
 * /usr/bin/env bash /Users/alba/mydev/festival-tap/cloud-deploy/scripts/run-jdk-app.sh 8080
 *
 * # 1. Create a dispenser (201 Created -> JSON containing "id")
 * DISPENSER_ID=$(curl -sS -X POST http://localhost:8080/api/v1/dispenser \
 *   -u admin:admax \
 *   -H "Content-Type: application/json" \
 *   -d '{"flow_volume": 0.064}' | node -e "const d = JSON.parse(require('fs').readFileSync(0, 'utf8')); console.log(d.id ?? '');")
 *
 * echo "Created dispenser: $DISPENSER_ID"
 *
 * # 2. List dispensers (200 OK -> JSON array containing the created dispenser and flow_volume)
 * curl -i -X GET http://localhost:8080/api/v1/dispenser \
 *   -u admin:admax
 *
 * # 3. Open the tap at TS_OPEN (204 No Content)
 * TS_OPEN=$(date -u +"%Y-%m-%dT%H:%M:%SZ")
 * curl -i -X PUT "http://localhost:8080/api/v1/dispenser/${DISPENSER_ID}/status" \
 *   -u admin:admax \
 *   -H "Content-Type: application/json" \
 *   -d "{\"status\":\"open\",\"updated_at\":\"${TS_OPEN}\"}"
 *
 * sleep 1
 *
 * # 4. Close the tap at TS_CLOSE (204 No Content)
 * TS_CLOSE=$(date -u +"%Y-%m-%dT%H:%M:%SZ")
 * curl -i -X PUT "http://localhost:8080/api/v1/dispenser/${DISPENSER_ID}/status" \
 *   -u admin:admax \
 *   -H "Content-Type: application/json" \
 *   -d "{\"status\":\"close\",\"updated_at\":\"${TS_CLOSE}\"}"
 *
 * # 5. Retrieve spending report (200 OK -> aggregated "amount" and "usages" interval)
 * curl -i -X GET "http://localhost:8080/api/v1/dispenser/${DISPENSER_ID}/spending" \
 *   -u admin:admax
 * }</pre>
 *
 * Note on authentication: This assembly doesn't include authorization, so credentials
 * such as {@code admin:admax} (or {@code Authorization: Basic ...} headers) are purely
 * illustrative and not required by the server. They are omitted from the test
 * requests and can be reintroduced once authentication/authorization is wired in.
 *
 * <h2>Step-by-Step Mapping in This Suite</h2>
 * <ul>
 *   <li><b>Server setup &amp; teardown:</b> Replaces {@code mvn clean install} +
 *       {@code run-jdk-app.sh 8080} with {@code JdkConfig.forPort(findFreePort())},
 *       {@code new PureJdkAppFactory(config).assemble()}, and {@code AutoCloseable}
 *       cleanup on a non-conflicting port.</li>
 *   <li><b>Create ({@code POST /api/v1/dispenser}):</b> Sends {@code {"flow_volume": 0.064}},
 *       asserts HTTP {@code 201}, and extracts {@code id} (analogous to parsing {@code d.id}
 *       into {@code DISPENSER_ID}).</li>
 *   <li><b>List ({@code GET /api/v1/dispenser}):</b> Asserts HTTP {@code 200} and verifies
 *       both the created {@code DISPENSER_ID} and {@code flow_volume} ({@code 0.064}) are
 *       present in the returned JSON collection.</li>
 *   <li><b>Open &amp; Close ({@code PUT /api/v1/dispenser/{id}/status}):</b> Sends
 *       {@code {"status":"open","updated_at":"..."}} followed by
 *       {@code {"status":"close","updated_at":"..."}}, asserting HTTP {@code 204} on each
 *       transition and preserving the exact ISO-8601 timestamps.</li>
 *   <li><b>Spending Report ({@code GET /api/v1/dispenser/{id}/spending}):</b> Asserts HTTP
 *       {@code 200}, verifies a positive {@code amount}, and confirms {@code usages} records
 *       the open/close window.</li>
 * </ul>
 *
 * @since 1.0.0
 */
class PureJdkEndToEndWorkflowTest {

    private static final String API_V1_PREFIX = "/api/v1";
    private static final String DISPENSER_PATH = API_V1_PREFIX + "/dispenser";
    private static final double SAMPLE_FLOW_VOLUME = 0.064;
    private static final String CREATE_DISPENSER_JSON = """
            {"flow_volume": 0.064}
            """;

    private static final Pattern AMOUNT_PATTERN =
            Pattern.compile("\"amount\"\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)");
    private static final Pattern FLOW_VOLUME_PATTERN =
            Pattern.compile("\"flow_volume\"\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)");

    private record HttpResponse(int status, String body) {
    }

    @Test
    void executesFullDispenserLifecycleAndSpendingReportOverHttp() throws Exception {
        int port = findFreePort();
        JdkConfig config = JdkConfig.forPort(port);
        String basicAuth = basicAuthHeader(config);

        try (JdkHttpServerLifecycle assembly = new PureJdkAppFactory(config).assemble()) {
            startAssemblyIfSupported(assembly);
            String baseUrl = "http://localhost:" + assembly.port();

            // 1. Create dispenser (POST /api/v1/dispenser)
            HttpResponse createResponse = sendRequest(
                    baseUrl + DISPENSER_PATH,
                    "POST",
                    CREATE_DISPENSER_JSON,
                    basicAuth
            );
            assertEquals(201, createResponse.status(), "Expected 201 creating dispenser: " + createResponse.body());
            String dispenserId = extractRequiredId(createResponse.body());
            assertNotNull(dispenserId);
            assertFalse(dispenserId.isBlank());

            // 2. List dispensers (GET /api/v1/dispenser)
            HttpResponse listResponse = sendRequest(
                    baseUrl + DISPENSER_PATH,
                    "GET",
                    null,
                    basicAuth
            );
            assertEquals(200, listResponse.status(), "Expected 200 listing dispensers: " + listResponse.body());
            assertTrue(
                    listResponse.body().contains(dispenserId),
                    "Expected created dispenser ID in list response: " + listResponse.body()
            );
            assertEquals(
                    SAMPLE_FLOW_VOLUME,
                    extractRequiredDouble(FLOW_VOLUME_PATTERN, listResponse.body(), "flow_volume"),
                    1e-6
            );

            // 3. Open tap (PUT /api/v1/dispenser/{id}/status)
            String statusUrl = baseUrl + DISPENSER_PATH + "/" + dispenserId + "/status";
            Instant openedAt = Instant.now().minusSeconds(10);
            HttpResponse openResponse = sendRequest(
                    statusUrl,
                    "PUT",
                    statusPayload("open", openedAt.toString()),
                    basicAuth
            );
            assertEquals(204, openResponse.status(), "Expected 204 opening dispenser: " + openResponse.body());

            // 4. Close tap (PUT /api/v1/dispenser/{id}/status)
            Instant closedAt = Instant.now();
            HttpResponse closeResponse = sendRequest(
                    statusUrl,
                    "PUT",
                    statusPayload("close", closedAt.toString()),
                    basicAuth
            );
            assertEquals(204, closeResponse.status(), "Expected 204 closing dispenser: " + closeResponse.body());

            // 5. Fetch spending report (GET /api/v1/dispenser/{id}/spending)
            HttpResponse spendingResponse = sendRequest(
                    baseUrl + DISPENSER_PATH + "/" + dispenserId + "/spending",
                    "GET",
                    null,
                    basicAuth
            );
            assertEquals(200, spendingResponse.status(), "Expected 200 from spending report: " + spendingResponse.body());
            double amount = extractRequiredDouble(AMOUNT_PATTERN, spendingResponse.body(), "amount");
            assertTrue(amount > 0.0, "Expected positive spending amount, got: " + spendingResponse.body());
            assertTrue(
                    spendingResponse.body().contains("\"usages\""),
                    "Expected usages array in spending report: " + spendingResponse.body()
            );
            assertTrue(
                    spendingResponse.body().contains(openedAt.toString()),
                    "Expected opened_at timestamp in spending report: " + spendingResponse.body()
            );
            assertTrue(
                    spendingResponse.body().contains(closedAt.toString()),
                    "Expected closed_at timestamp in spending report: " + spendingResponse.body()
            );
        }
    }

    @Test
    void returnsOkForGetDispensersWithoutAuthCredentials() throws Exception {
        int port = findFreePort();
        JdkConfig config = JdkConfig.forPort(port);

        try (JdkHttpServerLifecycle assembly = new PureJdkAppFactory(config).assemble()) {
            startAssemblyIfSupported(assembly);

            HttpResponse response = sendRequest(
                    "http://localhost:" + assembly.port() + DISPENSER_PATH,
                    "GET",
                    null,
                    null
            );
            assertEquals(200, response.status(), "Expected 200 listing dispensers: " + response.body());
            assertTrue(response.body().trim().startsWith("["), "Expected JSON array body, got: " + response.body());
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

    private static double extractRequiredDouble(Pattern pattern, String json, String fieldName) {
        Matcher matcher = pattern.matcher(json);
        if (matcher.find()) {
            return Double.parseDouble(matcher.group(1));
        }
        throw new AssertionError("Missing numeric \"" + fieldName + "\" in response body: " + json);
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