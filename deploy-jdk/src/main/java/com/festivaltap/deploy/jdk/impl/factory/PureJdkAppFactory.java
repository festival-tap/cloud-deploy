package com.festivaltap.deploy.jdk.impl.factory;

import com.festival.tap.core.domain.service.TapEventIngressService;
import com.festival.tap.core.domain.service.TapService;
import com.festival.tap.core.domain.service.TapUsageReportService;
import com.festival.tap.core.ports.in.TapCreationUseCase;
import com.festival.tap.core.ports.in.TapEventIngressUseCase;
import com.festival.tap.core.ports.in.TapListUseCase;
import com.festival.tap.core.ports.in.TapUsageReportFetchingUseCase;
import com.festival.tap.core.ports.out.PricingPort;
import com.festival.tap.core.ports.out.TapEventFetchingPort;
import com.festival.tap.core.ports.out.TapEventPublishingPort;
import com.festival.tap.core.ports.out.TapRegistryPort;
import com.festival.tap.core.ports.out.TimeProviderPort;
import com.festival.tap.ingress.Ingress;
import com.festival.tap.ingress.Jdk;
import com.festival.tap.ingress.TapHttpServer;
import com.festivaltap.deploy.jdk.api.factory.AppFactory;
import com.festivaltap.deploy.jdk.api.health.HealthCheckController;
import com.festivaltap.deploy.jdk.impl.config.JdkConfig;
import com.festivaltap.persistence.api.TapPersistence;

import java.util.Objects;

/**
 * Pure-JDK {@link AppFactory} implementation that assembles {@link JdkHttpServerLifecycle}
 * instances without AWS SDK dependencies.
 *
 * <p>Components are constructed in strict inward dependency order from a
 * {@link JdkConfig} (either {@link #config()} via {@link #assemble()} or an
 * explicit override via {@link #assemble(JdkConfig)}):
 * <ol>
 *   <li>{@link #createPersistence(JdkConfig)}</li>
 *   <li>{@link #createCore(JdkConfig, PersistenceComponents)}</li>
 *   <li>{@link #createIngress(JdkConfig, CoreComponents)}</li>
 * </ol>
 *
 * @since 1.0.0
 */
public final class PureJdkAppFactory implements AppFactory<JdkConfig, JdkHttpServerLifecycle> {

    private final JdkConfig defaultConfig;

    /**
     * Creates a pure-JDK application factory using the given default configuration.
     *
     * @param defaultConfig default runtime configuration for {@link #assemble()}
     */
    public PureJdkAppFactory(JdkConfig defaultConfig) {
        this.defaultConfig = AppFactory.requireNonNullConfig(defaultConfig, "defaultConfig");
    }

    @Override
    public JdkConfig config() {
        return defaultConfig;
    }

    @Override
    public PersistenceComponents createPersistence(JdkConfig config) {
        AppFactory.requireNonNullConfig(config, "config");

        TapPersistence persistence = TapPersistence.inMemory();
        return new JdkPersistenceComponents(
                persistence,
                persistence,
                persistence,
                persistence
        );
    }

    @Override
    public CoreComponents createCore(JdkConfig config, PersistenceComponents persistence) {
        AppFactory.requireNonNullConfig(config, "config");
        Objects.requireNonNull(persistence, "persistence must not be null");
        JdkPersistenceComponents jdkPersistence = (JdkPersistenceComponents) persistence;

        TapService tapService = new TapService(jdkPersistence.tapRegistry());
        TapEventIngressService eventIngressService = new TapEventIngressService(
                jdkPersistence.tapRegistry(),
                jdkPersistence.tapEventFetching(),
                jdkPersistence.tapEventPublishing()
        );

        PricingPort pricingPort = new PricingPort() {};
        TimeProviderPort timeProvider = new TimeProviderPort() {};

        TapUsageReportService usageReportService = new TapUsageReportService(
                jdkPersistence.tapRegistry(),
                jdkPersistence.tapEventFetching(),
                pricingPort,
                timeProvider
        );

        return new JdkCoreComponents(
                jdkPersistence,
                tapService,
                tapService,
                eventIngressService,
                usageReportService
        );
    }

    @Override
    public IngressComponents createIngress(JdkConfig config, CoreComponents core) {
        AppFactory.requireNonNullConfig(config, "config");
        Objects.requireNonNull(core, "core must not be null");
        JdkCoreComponents jdkCore = (JdkCoreComponents) core;

        TapHttpServer httpServer = Ingress.using(Jdk.httpServer(config.port()))
                .useCases(
                        jdkCore.createTapUseCase(),
                        jdkCore.listTapsUseCase(),
                        jdkCore.tapEventUseCase(),
                        jdkCore.usageReportUseCase()
                );
        HealthCheckController healthCheckController =
                HealthCheckController.fromReadiness(() -> httpServer.port() > 0);
        return new JdkIngressComponents(jdkCore, httpServer, healthCheckController);
    }

    @Override
    public JdkHttpServerLifecycle assemble(JdkConfig overrideConfig) {
        AppFactory.requireNonNullConfig(overrideConfig, "overrideConfig");
        PersistenceComponents persistence = createPersistence(overrideConfig);
        CoreComponents core = createCore(overrideConfig, persistence);
        IngressComponents ingress = createIngress(overrideConfig, core);
        JdkIngressComponents jdkIngress = (JdkIngressComponents) ingress;
        return new DefaultJdkHttpServerLifecycle(
                overrideConfig,
                jdkIngress,
                jdkIngress.healthCheckController()
        );
    }

    /**
     * Holder for pure-JDK persistence components created by {@link #createPersistence(JdkConfig)}.
     */
    public record JdkPersistenceComponents(
            TapPersistence persistence,
            TapRegistryPort tapRegistry,
            TapEventFetchingPort tapEventFetching,
            TapEventPublishingPort tapEventPublishing
    ) implements PersistenceComponents {
        public JdkPersistenceComponents {
            Objects.requireNonNull(persistence, "persistence must not be null");
            Objects.requireNonNull(tapRegistry, "tapRegistry must not be null");
            Objects.requireNonNull(tapEventFetching, "tapEventFetching must not be null");
            Objects.requireNonNull(tapEventPublishing, "tapEventPublishing must not be null");
        }
    }

    /**
     * Holder for domain core use cases created by {@link #createCore(JdkConfig, PersistenceComponents)}.
     */
    public record JdkCoreComponents(
            PersistenceComponents persistence,
            TapCreationUseCase createTapUseCase,
            TapListUseCase listTapsUseCase,
            TapEventIngressUseCase tapEventUseCase,
            TapUsageReportFetchingUseCase usageReportUseCase
    ) implements CoreComponents {
        public JdkCoreComponents {
            Objects.requireNonNull(persistence, "persistence must not be null");
            Objects.requireNonNull(createTapUseCase, "createTapUseCase must not be null");
            Objects.requireNonNull(listTapsUseCase, "listTapsUseCase must not be null");
            Objects.requireNonNull(tapEventUseCase, "tapEventUseCase must not be null");
            Objects.requireNonNull(usageReportUseCase, "usageReportUseCase must not be null");
        }
    }

    /**
     * Holder for pure-JDK ingress components created by {@link #createIngress(JdkConfig, CoreComponents)}.
     */
    public record JdkIngressComponents(
            CoreComponents core,
            TapHttpServer httpServer,
            HealthCheckController healthCheckController
    ) implements IngressComponents {
        public JdkIngressComponents {
            Objects.requireNonNull(core, "core must not be null");
            Objects.requireNonNull(httpServer, "httpServer must not be null");
            Objects.requireNonNull(healthCheckController, "healthCheckController must not be null");
        }
    }
}
