package com.festivaltap.deploy.jdk.impl.factory;

import com.festival.tap.ingress.TapHttpServer;
import com.festivaltap.deploy.jdk.api.factory.AppFactory;
import com.festivaltap.deploy.jdk.api.health.HealthCheckController;
import com.festivaltap.deploy.jdk.api.health.HealthStatus;
import com.festivaltap.deploy.jdk.impl.config.JdkConfig;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Pure-JDK {@link JdkHttpServerLifecycle} implementation backed by {@link TapHttpServer}.
 *
 * @since 1.0.0
 */
public final class DefaultJdkHttpServerLifecycle implements JdkHttpServerLifecycle {

    private final int port;
    private final PureJdkAppFactory.JdkIngressComponents ingress;
    private final TapHttpServer tapHttpServer;
    private final HealthCheckController healthCheckController;
    private final AtomicBoolean started = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);

    /**
     * Creates a pure-JDK HTTP assembly bound to the configured port.
     *
     * @param config pure-JDK assembly configuration
     * @param ingress wired ingress components for this assembly
     */
    public DefaultJdkHttpServerLifecycle(JdkConfig config, AppFactory.IngressComponents ingress) {
        this(config, ingress, null);
    }

    /**
     * Creates a pure-JDK HTTP assembly bound to the configured port with an optional
     * {@link HealthCheckController}, combining lifecycle readiness ({@link #isHealthy()})
     * with any provided controller.
     *
     * @param config pure-JDK assembly configuration
     * @param ingress wired ingress components for this assembly
     * @param healthCheckController optional health check controller
     */
    public DefaultJdkHttpServerLifecycle(
            JdkConfig config,
            AppFactory.IngressComponents ingress,
            HealthCheckController healthCheckController
    ) {
        JdkConfig nonNullConfig = AppFactory.requireNonNullConfig(config, "config");
        Objects.requireNonNull(ingress, "ingress must not be null");
        if (!(ingress instanceof PureJdkAppFactory.JdkIngressComponents jdkIngress)) {
            throw new IllegalArgumentException(
                    "Expected PureJdkAppFactory.JdkIngressComponents, got: " + ingress.getClass().getName()
            );
        }
        this.ingress = jdkIngress;
        this.tapHttpServer = Objects.requireNonNull(jdkIngress.httpServer(), "httpServer must not be null");
        this.port = nonNullConfig.port();

        HealthCheckController delegate = healthCheckController != null
                ? healthCheckController
                : HealthCheckController.fromReadiness(this::isHealthy);
        this.healthCheckController = () -> {
            if (!isHealthy()) {
                return HealthStatus.down();
            }
            HealthStatus status = delegate.check();
            return status != null && "UP".equalsIgnoreCase(status.status())
                    ? HealthStatus.up()
                    : HealthStatus.down();
        };
    }

    @Override
    public void start() {
        if (closed.get()) {
            throw new IllegalStateException("Cannot start a closed JdkHttpServerLifecycle");
        }
        if (started.compareAndSet(false, true)) {
            tapHttpServer.start();
        }
    }

    @Override
    public int port() {
        int boundPort = tapHttpServer.port();
        return boundPort > 0 ? boundPort : port;
    }

    @Override
    public boolean isHealthy() {
        return started.get() && !closed.get();
    }

    /**
     * Returns the {@link HealthCheckController} reflecting this lifecycle's health state.
     */
    public HealthCheckController healthCheckController() {
        return healthCheckController;
    }

    /**
     * Evaluates the current {@link HealthStatus} for this lifecycle.
     */
    public HealthStatus healthStatus() {
        return healthCheckController.check();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            tapHttpServer.stop();
        }
    }

    public PureJdkAppFactory.JdkIngressComponents ingressComponents() {
        return ingress;
    }
}