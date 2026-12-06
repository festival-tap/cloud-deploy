package com.festivaltap.deploy.jdk.app.factory.httpserver;

import com.festival.tap.ingress.TapHttpServer;
import com.festivaltap.deploy.jdk.app.config.JdkConfig;
import com.festivaltap.deploy.jdk.app.factory.assembley.AppFactory;
import com.festivaltap.deploy.jdk.app.factory.assembley.PureJdkAppFactory;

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
    private final AtomicBoolean started = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);

    /**
     * Creates a pure-JDK HTTP assembly bound to the configured port.
     *
     * @param config pure-JDK assembly configuration
     * @param ingress wired ingress components for this assembly
     */
    public DefaultJdkHttpServerLifecycle(JdkConfig config, AppFactory.IngressComponents ingress) {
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
    }

    @Override
    public void start() {
        if (closed.get()) {
            throw new IllegalStateException("Cannot start a closed JdkHttpAssembly");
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