package com.festivaltap.deploy.jdk.app.factory.assembley;

import com.festivaltap.deploy.jdk.app.config.AssemblyConfig;

import java.util.Objects;

/**
 * Factory contract responsible for wiring Festival Tap components into a
 * runnable {@link AppAssembly} for a given {@link AssemblyConfig} type.
 *
 * <p>Implementations structure assembly into three sequential stages so
 * dependency direction stays strictly inward from transport/ingress to domain
 * core to persistence:
 * <ol>
 *   <li>{@link #createPersistence(AssemblyConfig)}</li>
 *   <li>{@link #createCore(AssemblyConfig, PersistenceComponents)}</li>
 *   <li>{@link #createIngress(AssemblyConfig, CoreComponents)}</li>
 * </ol>
 *
 * <h2>Pure-JDK HTTP Assembly Example</h2>
 * <pre>{@code
 * JdkConfig jdkConfig = JdkConfig.forPort(8080);
 * AppFactory<JdkConfig, JdkHttpAssembly> jdkFactory = new PureJdkAppFactory(jdkConfig);
 *
 * try (JdkHttpAssembly app = jdkFactory.assemble()) {
 *     app.start();
 *     // Serve HTTP traffic against http://localhost:<app.port()>/health
 * }
 * }</pre>
 *
 * <h2>AWS Assembly Example</h2>
 * <pre>{@code
 * // In the AWS deployment module (com.festivaltap.deploy.aws):
 * AppFactory<AwsConfig, AwsAssembly> awsFactory = new AwsAppFactory(AwsConfig.fromEnv());
 * AwsAssembly awsApp = awsFactory.assemble();
 * }</pre>
 *
 * <h2>Component Holders</h2>
 * <p>{@link PersistenceComponents}, {@link CoreComponents}, and
 * {@link IngressComponents} carry wired objects between assembly stages without
 * exposing internal implementation details prematurely.
 *
 * @param <C> deployment configuration type extending {@link AssemblyConfig}
 * @param <A> assembled application type extending {@link AppAssembly}
 * @since 1.0.0
 */
public interface AppFactory<C extends AssemblyConfig, A extends AppAssembly> {

    /**
     * Marker interface for persistence-layer components created during assembly.
     */
    interface PersistenceComponents {
    }

    /**
     * Marker interface for domain core components created during assembly.
     */
    interface CoreComponents {
    }

    /**
     * Marker interface for transport/ingress components created during assembly.
     */
    interface IngressComponents {
    }

    /**
     * Returns the default configuration held by this factory.
     */
    C config();

    /**
     * Creates persistence components for the given configuration.
     */
    PersistenceComponents createPersistence(C config);

    /**
     * Creates domain core components backed by the given persistence components.
     */
    CoreComponents createCore(C config, PersistenceComponents persistence);

    /**
     * Creates ingress components backed by the given core components.
     */
    IngressComponents createIngress(C config, CoreComponents core);

    /**
     * Assembles a new application instance using {@link #config()}.
     */
    default A assemble() {
        return assemble(config());
    }

    /**
     * Assembles a new application instance using an explicit override configuration.
     */
    A assemble(C overrideConfig);

    /**
     * Helper to guard non-null configurations consistently across implementations.
     */
    static <T> T requireNonNullConfig(T value, String name) {
        return Objects.requireNonNull(value, name + " must not be null");
    }
}