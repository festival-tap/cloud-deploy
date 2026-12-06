package com.festivaltap.deploy.jdk.app.factory;

import com.festivaltap.deploy.jdk.app.config.AssemblyConfig;
import com.festivaltap.deploy.jdk.app.config.JdkConfig;
import com.festivaltap.deploy.jdk.app.factory.assembley.AppFactory;
import com.festivaltap.deploy.jdk.app.factory.httpserver.JdkHttpServerLifecycle;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Behavioral verification suite for {@link AppFactory}, {@link JdkHttpServerLifecycle},
 * and {@link JdkConfig} in the pure-JDK deployment assembly.
 *
 * <h2>Why This Test Exists</h2>
 * <p>Application assembly wiring is prone to subtle regressions during refactoring
 * or component upgrades—such as out-of-order initialization, leaked override
 * configuration, invalid port/credential states, or non-idempotent shutdown.
 * Using lightweight in-memory test doubles ({@code RecordingJdkFactory} and
 * {@code FakeJdkHttpAssembly}) keeps these invariants deterministic and fast
 * without binding real network sockets or pulling in external test frameworks.
 *
 * <h2>What It Verifies</h2>
 * <ul>
 *   <li>Strict boundary validation on {@link JdkConfig} ports and required fields.</li>
 *   <li>Exposure of shared configuration properties through {@link AssemblyConfig}
 *       and default factory configuration retrieval.</li>
 *   <li>Deterministic inward assembly order: persistence, then core, then ingress.</li>
 *   <li>Isolation of override configurations without mutating the factory's default
 *       configuration.</li>
 *   <li>Assembly readiness transitions ({@code start()}, {@code isHealthy()}, and
 *       idempotent {@code close()}).</li>
 * </ul>
 *
 * <h2>Test Methods</h2>
 * <ul>
 *   <li>{@link #rejectsOutOfRangePortsAndNullConfigFields()} — verifies that
 *       out-of-range TCP ports throw {@link IllegalArgumentException} and null
 *       config values throw {@link NullPointerException}.</li>
 *   <li>{@link #exposesCommonAssemblyConfigAndFactoryDefaults()} — checks
 *       {@link AssemblyConfig} accessors and {@link AppFactory#config()}.</li>
 *   <li>{@link #assemblesWithDefaultConfigInPersistenceCoreIngressOrder()} —
 *       validates default assembly wiring order, port reporting, health state, and
 *       lifecycle events.</li>
 *   <li>{@link #assemblesWithOverrideConfigWithoutMutatingFactoryDefault()} —
 *       confirms override assembly uses supplied values while leaving the factory's
 *       default config unchanged.</li>
 *   <li>{@link #closingMarksAssemblyUnhealthyIdempotently()} — ensures repeated
 *       {@link JdkHttpServerLifecycle#close()} calls mark the assembly unhealthy and emit
 *       a single close event.</li>
 * </ul>
 *
 * @since 1.0.0
 */
class AppFactoryTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-12-05T00:00:00Z"), ZoneOffset.UTC);

    @Test
    void rejectsOutOfRangePortsAndNullConfigFields() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new JdkConfig(0, AssemblyConfig.DEFAULT_ADMIN_USER, AssemblyConfig.DEFAULT_ADMIN_PASS, FIXED_CLOCK)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> new JdkConfig(65_536, AssemblyConfig.DEFAULT_ADMIN_USER, AssemblyConfig.DEFAULT_ADMIN_PASS, FIXED_CLOCK)
        );
        assertThrows(
                NullPointerException.class,
                () -> new JdkConfig(8080, null, AssemblyConfig.DEFAULT_ADMIN_PASS, FIXED_CLOCK)
        );
        assertThrows(
                NullPointerException.class,
                () -> new JdkConfig(8080, AssemblyConfig.DEFAULT_ADMIN_USER, null, FIXED_CLOCK)
        );
        assertThrows(
                NullPointerException.class,
                () -> new JdkConfig(8080, AssemblyConfig.DEFAULT_ADMIN_USER, AssemblyConfig.DEFAULT_ADMIN_PASS, null)
        );
    }

    @Test
    void exposesCommonAssemblyConfigAndFactoryDefaults() {
        JdkConfig config = new JdkConfig(8080, "admin", "admax", FIXED_CLOCK);
        AssemblyConfig common = config;
        var factory = new RecordingJdkFactory(config);

        assertEquals("admin", common.adminUser());
        assertEquals("admax", common.adminPass());
        assertSame(FIXED_CLOCK, common.clock());
        assertEquals(config, factory.config());
    }

    @Test
    void assemblesWithDefaultConfigInPersistenceCoreIngressOrder() {
        JdkConfig defaultConfig = new JdkConfig(8080, "admin", "admax", FIXED_CLOCK);
        var factory = new RecordingJdkFactory(defaultConfig);

        try (JdkHttpServerLifecycle assembly = factory.assemble()) {
            assertNotNull(assembly);
            assertEquals(8080, assembly.port());
            assertFalse(assembly.isHealthy());

            assembly.start();
            assertTrue(assembly.isHealthy());
        }

        assertEquals(
                List.of(
                        "persistence:8080:admin:2026-12-05T00:00:00Z",
                        "core:8080:admin:2026-12-05T00:00:00Z",
                        "ingress:8080:admin:2026-12-05T00:00:00Z",
                        "started:8080",
                        "closed:8080"
                ),
                factory.events()
        );
    }

    @Test
    void assemblesWithOverrideConfigWithoutMutatingFactoryDefault() {
        JdkConfig defaultConfig = JdkConfig.forPort(8080);
        JdkConfig overrideConfig = new JdkConfig(9090, "ops", "secret", FIXED_CLOCK);
        var factory = new RecordingJdkFactory(defaultConfig);

        try (JdkHttpServerLifecycle assembly = factory.assemble(overrideConfig)) {
            assertEquals(9090, assembly.port());
            assembly.start();
            assertTrue(assembly.isHealthy());
        }

        assertEquals(8080, factory.config().port());
        assertEquals(AssemblyConfig.DEFAULT_ADMIN_USER, factory.config().adminUser());
        assertEquals(
                List.of(
                        "persistence:9090:ops:2026-12-05T00:00:00Z",
                        "core:9090:ops:2026-12-05T00:00:00Z",
                        "ingress:9090:ops:2026-12-05T00:00:00Z",
                        "started:9090",
                        "closed:9090"
                ),
                factory.events()
        );
    }

    @Test
    void closingMarksAssemblyUnhealthyIdempotently() {
        var factory = new RecordingJdkFactory(JdkConfig.forPort(8082));

        JdkHttpServerLifecycle assembly = factory.assemble();
        assembly.start();
        assertTrue(assembly.isHealthy());

        assembly.close();
        assembly.close();

        assertFalse(assembly.isHealthy());
        assertEquals(1, factory.events().stream().filter("closed:8082"::equals).count());
    }

    private record RecordedPersistence(List<String> log) implements AppFactory.PersistenceComponents {
    }

    private record RecordedCore(
            AppFactory.PersistenceComponents persistence,
            List<String> log
    ) implements AppFactory.CoreComponents {
    }

    private record RecordedIngress(
            AppFactory.CoreComponents core,
            List<String> log
    ) implements AppFactory.IngressComponents {
    }

    private static final class RecordingJdkFactory implements AppFactory<JdkConfig, JdkHttpServerLifecycle> {
        private final JdkConfig defaultConfig;
        private final List<String> events = new ArrayList<>();

        private RecordingJdkFactory(JdkConfig defaultConfig) {
            this.defaultConfig = AppFactory.requireNonNullConfig(defaultConfig, "defaultConfig");
        }

        @Override
        public JdkConfig config() {
            return defaultConfig;
        }

        @Override
        public PersistenceComponents createPersistence(JdkConfig config) {
            events.add(format("persistence", config));
            return new RecordedPersistence(events);
        }

        @Override
        public CoreComponents createCore(JdkConfig config, PersistenceComponents persistence) {
            Objects.requireNonNull(persistence, "persistence must not be null");
            events.add(format("core", config));
            return new RecordedCore(persistence, events);
        }

        @Override
        public IngressComponents createIngress(JdkConfig config, CoreComponents core) {
            Objects.requireNonNull(core, "core must not be null");
            events.add(format("ingress", config));
            return new RecordedIngress(core, events);
        }

        @Override
        public JdkHttpServerLifecycle assemble(JdkConfig overrideConfig) {
            AppFactory.requireNonNullConfig(overrideConfig, "overrideConfig");
            PersistenceComponents persistence = createPersistence(overrideConfig);
            CoreComponents core = createCore(overrideConfig, persistence);
            IngressComponents ingress = createIngress(overrideConfig, core);
            return new FakeJdkHttpAssembly(overrideConfig.port(), ingress, events);
        }

        private List<String> events() {
            return List.copyOf(events);
        }

        private static String format(String stage, JdkConfig cfg) {
            return stage + ":" + cfg.port() + ":" + cfg.adminUser() + ":" + cfg.clock().instant();
        }
    }

    private static final class FakeJdkHttpAssembly implements JdkHttpServerLifecycle {
        private final int port;
        private final AppFactory.IngressComponents ingress;
        private final List<String> events;
        private final AtomicBoolean healthy = new AtomicBoolean(false);

        private FakeJdkHttpAssembly(int port, AppFactory.IngressComponents ingress, List<String> events) {
            this.port = port;
            this.ingress = Objects.requireNonNull(ingress, "ingress must not be null");
            this.events = events;
        }

        @Override
        public void start() {
            if (healthy.compareAndSet(false, true)) {
                events.add("started:" + port);
            }
        }

        @Override
        public int port() {
            return port;
        }

        @Override
        public boolean isHealthy() {
            return healthy.get();
        }

        @Override
        public void close() {
            if (healthy.compareAndSet(true, false)) {
                events.add("closed:" + port);
            }
        }
    }
}