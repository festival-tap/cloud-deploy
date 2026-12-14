package com.festivaltap.deploy.jdk.acceptance.tck;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Reusable Technology Compatibility Kit (TCK) base class that resolves a
 * user-stories acceptance directory, starts a target Festival Tap runtime (or
 * reuses an external {@code BASE_URL}), polls readiness, and sequentially
 * executes discovered {@code test-us-*.sh} scripts via {@link ProcessBuilder}.
 *
 * <h2>Resolving the Acceptance Suite Source</h2>
 * <p>Rather than hardcoding script names or embedding test assertions in Java,
 * the harness resolves the target subdirectory inside the external
 * {@code user-stories} repository (defaulting to {@code acceptance-back} via
 * {@link #acceptanceSuiteSubdirectory()}) and scans it for matching
 * {@code test-us-*.sh} files.</p>
 *
 * <ul>
 *   <li><strong>Directory lookup ({@link #resolveSuiteDir(String)}):</strong>
 *       Checks {@code USER_STORIES_DIR} or {@code -Duser.stories.dir} first
 *       (resolving {@code <root>/<subdir>} and {@code <root>}), then falls back
 *       to common relative sibling paths ({@code ../../user-stories/<subdir>} and
 *       {@code ../user-stories/<subdir>}), throwing an
 *       {@link IllegalStateException} if no directory exists.</li>
 *   <li><strong>Script discovery &amp; ordering:</strong> Lists regular
 *       {@code test-us-*.sh} files in that directory, applies the subclass
 *       {@link #acceptScript(Path)} filter hook, and sorts them deterministically
 *       by filename so coupled stateful scenarios run in a repeatable order.</li>
 *   <li><strong>Local &amp; CI provisioning:</strong> Locally, point
 *       {@code USER_STORIES_DIR} to your {@code user-stories} checkout or rely
 *       on the sibling directory layout; in CI, check out
 *       {@code festival-tap/user-stories} (such as at a pinned release tag)
 *       alongside {@code cloud-deploy} and expose {@code USER_STORIES_DIR}.</li>
 * </ul>
 */
public abstract class AbstractUserStoriesAcceptanceTck {

    private static final Duration DEFAULT_READINESS_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration DEFAULT_SCRIPT_TIMEOUT = Duration.ofMinutes(2);

    /**
     * Represents a running or reachable system under test for a TCK execution.
     */
    public record RunningTarget(
            URI baseUrl,
            int port,
            String adminUser,
            String adminPass,
            AutoCloseable closer
    ) implements AutoCloseable {

        public RunningTarget {
            Objects.requireNonNull(baseUrl, "baseUrl must not be null");
            Objects.requireNonNull(adminUser, "adminUser must not be null");
            Objects.requireNonNull(adminPass, "adminPass must not be null");
            closer = closer != null ? closer : () -> { };
        }

        @Override
        public void close() throws Exception {
            closer.close();
        }
    }

    /**
     * Starts or resolves the target assembly for this TCK run.
     */
    protected abstract RunningTarget startTarget() throws Exception;

    /**
     * Directory inside {@code user-stories} containing the acceptance scripts
     * to scan and execute. Defaults to {@code acceptance-back}.
     */
    protected String acceptanceSuiteSubdirectory() {
        return "acceptance-back";
    }

    /**
     * Optional filter hook for discovered script paths without hardcoding
     * specific story filenames in the base TCK.
     */
    protected boolean acceptScript(Path script) {
        return true;
    }

    /**
     * Maximum time to wait for the target endpoint to respond before running scripts.
     */
    protected Duration readinessTimeout() {
        return DEFAULT_READINESS_TIMEOUT;
    }

    /**
     * Maximum time allowed for a single {@code test-us-*.sh} script process.
     */
    protected Duration scriptTimeout() {
        return DEFAULT_SCRIPT_TIMEOUT;
    }

    @Test
    void executesUserStoriesAcceptanceSuite() throws Exception {
        Path suiteDir = resolveSuiteDir(acceptanceSuiteSubdirectory());
        List<Path> scripts = discoverScripts(suiteDir);
        assertFalse(scripts.isEmpty(), "No matching test-us-*.sh scripts found in " + suiteDir);

        try (RunningTarget target = startTarget()) {
            waitForReadiness(target);

            int executed = 0;
            for (Path script : scripts) {
                runScript(script, suiteDir, target);
                executed++;
            }

            assertTrue(executed > 0, "Expected at least one acceptance script to execute");
        }
    }

    protected static int allocateFreePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to allocate ephemeral TCP port", e);
        }
    }

    protected static Path resolveSuiteDir(String subdirectory) {
        Objects.requireNonNull(subdirectory, "subdirectory must not be null");
        String configured = System.getenv("USER_STORIES_DIR");
        if (configured == null || configured.isBlank()) {
            configured = System.getProperty("user.stories.dir");
        }

        List<Path> candidates = new ArrayList<>();
        if (configured != null && !configured.isBlank()) {
            Path root = Path.of(configured.trim());
            candidates.add(root.resolve(subdirectory));
            candidates.add(root);
        }
        candidates.add(Path.of("../../user-stories").resolve(subdirectory));
        candidates.add(Path.of("../user-stories").resolve(subdirectory));

        for (Path candidate : candidates) {
            Path normalized = candidate.toAbsolutePath().normalize();
            if (Files.isDirectory(normalized)) {
                return normalized;
            }
        }

        throw new IllegalStateException(
                "Could not locate user-stories/" + subdirectory + ". Set USER_STORIES_DIR or -Duser.stories.dir."
        );
    }

    private List<Path> discoverScripts(Path suiteDir) {
        try (Stream<Path> stream = Files.list(suiteDir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> {
                        String name = p.getFileName().toString();
                        return name.startsWith("test-us-") && name.endsWith(".sh");
                    })
                    .filter(this::acceptScript)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to list acceptance scripts in " + suiteDir, e);
        }
    }

    private void waitForReadiness(RunningTarget target) throws InterruptedException {
        long deadlineNanos = System.nanoTime() + readinessTimeout().toNanos();
        String base = target.baseUrl().toString().replaceAll("/+$", "");
        List<String> probeUrls = List.of(base + "/dispenser", base + "/health");

        while (System.nanoTime() < deadlineNanos) {
            for (String url : probeUrls) {
                if (isReachable(url)) {
                    return;
                }
            }
            Thread.sleep(200);
        }

        fail("Timed out after " + readinessTimeout() + " waiting for target readiness at " + target.baseUrl());
    }

    private boolean isReachable(String urlString) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) URI.create(urlString).toURL().openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(1_000);
            conn.setReadTimeout(1_000);
            int code = conn.getResponseCode();
            return code >= 200 && code < 500;
        } catch (IOException e) {
            return false;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private void runScript(Path script, Path workingDir, RunningTarget target) throws Exception {
        ProcessBuilder pb = new ProcessBuilder("/usr/bin/env", "bash", script.toAbsolutePath().toString());
        pb.directory(workingDir.toFile());
        pb.redirectErrorStream(true);

        Map<String, String> env = pb.environment();
        env.put("BASE_URL", target.baseUrl().toString());
        env.put("PORT", Integer.toString(target.port()));
        env.put("ADMIN_USER", target.adminUser());
        env.put("ADMIN_PASS", target.adminPass());

        StringBuilder output = new StringBuilder();
        Process process = pb.start();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append(System.lineSeparator());
            }
        }

        boolean finished = process.waitFor(scriptTimeout().toMillis(), TimeUnit.MILLISECONDS);
        if (!finished) {
            process.destroyForcibly();
            fail("Acceptance script timed out (" + script.getFileName() + "):\n" + output);
        }

        int exitCode = process.exitValue();
        String combined = output.toString();
        if (exitCode != 0 || combined.contains("\nFAIL:") || combined.startsWith("FAIL:")) {
            fail("Acceptance script failed (" + script.getFileName() + ", exit=" + exitCode + "):\n" + combined);
        }
    }
}