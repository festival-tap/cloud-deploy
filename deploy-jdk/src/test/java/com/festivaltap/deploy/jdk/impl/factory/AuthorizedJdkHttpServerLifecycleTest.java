package com.festivaltap.deploy.jdk.impl.factory;

import com.festivaltap.deploy.jdk.impl.config.JdkConfig;
import com.festivaltap.deploy.jdk.impl.factory.AuthorizedJdkHttpServerLifecycle;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * HTTP integration tests for {@link AuthorizedJdkHttpServerLifecycle} verifying
 * public vs. protected route enforcement and HTTP Basic authentication end-to-end.
 *
 * @since 1.0.0
 */
class AuthorizedJdkHttpServerLifecycleTest {

    @Test
    void enforcesPublicAndAdminRoutesEndToEnd() throws Exception {
        int port = findFreePort();
        JdkConfig config = JdkConfig.forPort(port);

        try (AuthorizedJdkHttpServerLifecycle server = new AuthorizedJdkHttpServerLifecycle(config)) {
            server.start();
            assertTrue(server.isHealthy());
            String baseUrl = "http://localhost:" + server.port() + "/api/v1";

            // 1. Public PUT /status without auth must not return 401
            HttpResponse publicStatus = sendRequest(
                    baseUrl + "/dispenser/123/status",
                    "PUT",
                    "{\"status\":\"open\",\"updated_at\":\"2026-01-01T00:00:00Z\"}",
                    null
            );
            assertFalse(publicStatus.status() == 401, "Expected public PUT /status not to return 401");

            // 2. Protected POST /dispenser without auth -> 401
            HttpResponse unauthCreate = sendRequest(
                    baseUrl + "/dispenser",
                    "POST",
                    "{\"flow_volume\":0.064}",
                    null
            );
            assertEquals(401, unauthCreate.status());

            // 3. Protected POST /dispenser with valid admin credentials -> 201
            String validAuth = basicHeader("admin", "admax");
            HttpResponse authCreate = sendRequest(
                    baseUrl + "/dispenser",
                    "POST",
                    "{\"flow_volume\":0.065}",
                    validAuth
            );
            assertEquals(201, authCreate.status());

            // 4. Protected POST /dispenser with invalid credentials -> 401
            HttpResponse invalidCreate = sendRequest(
                    baseUrl + "/dispenser",
                    "POST",
                    "{\"flow_volume\":0.066}",
                    basicHeader("wrong", "wrong")
            );
            assertEquals(401, invalidCreate.status());

            // 5. Protected GET /spending without auth -> 401, with valid auth -> 200
            String createdId = extractId(authCreate.body());
            assertEquals(401, sendRequest(baseUrl + "/dispenser/" + createdId + "/spending", "GET", null, null).status());
            assertEquals(200, sendRequest(baseUrl + "/dispenser/" + createdId + "/spending", "GET", null, validAuth).status());
        }
    }

    private static String basicHeader(String user, String pass) {
        String raw = user + ":" + pass;
        return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static String extractId(String json) {
        int keyIdx = json.indexOf("\"id\"");
        int colonIdx = keyIdx >= 0 ? json.indexOf(':', keyIdx) : -1;
        int startQuote = colonIdx >= 0 ? json.indexOf('"', colonIdx + 1) : -1;
        int endQuote = startQuote >= 0 ? json.indexOf('"', startQuote + 1) : -1;
        return (startQuote >= 0 && endQuote > startQuote) ? json.substring(startQuote + 1, endQuote) : "123";
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private record HttpResponse(int status, String body) {
    }

    private static HttpResponse sendRequest(String url, String method, String body, String auth) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(2_000);
        conn.setReadTimeout(2_000);
        if (auth != null) {
            conn.setRequestProperty("Authorization", auth);
        }
        if (body != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            try (OutputStream out = conn.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        try {
            int status = conn.getResponseCode();
            InputStream stream = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String respBody = "";
            if (stream != null) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    respBody = br.lines().collect(Collectors.joining("\n"));
                }
            }
            return new HttpResponse(status, respBody);
        } finally {
            conn.disconnect();
        }
    }
}