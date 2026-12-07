package com.festivaltap.deploy.jdk.impl.config;

import com.festivaltap.deploy.jdk.api.config.AssemblyConfig;

import java.time.Clock;
import java.util.Objects;

/**
 * Runtime configuration for a pure-JDK local HTTP Festival Tap application
 * assembly.
 *
 * @param port      TCP port for the HTTP server (must be in {@code 1..65535})
 * @param adminUser administrator username for protected operations
 * @param adminPass administrator password or secret for protected operations
 * @param clock     clock used for time-dependent domain and session behavior
 * @since 1.0.0
 */
public record JdkConfig(
        int port,
        String adminUser,
        String adminPass,
        Clock clock
) implements AssemblyConfig {

    public static final int DEFAULT_PORT = 8080;

    public JdkConfig {
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException(
                    "port must be between 1 and 65535, got: " + port
            );
        }
        adminUser = Objects.requireNonNull(adminUser, "adminUser must not be null");
        adminPass = Objects.requireNonNull(adminPass, "adminPass must not be null");
        clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Creates a pure-JDK configuration with default admin credentials and a UTC
     * system clock on the given port.
     *
     * @param port target TCP port ({@code 1..65535})
     * @return new {@link JdkConfig} instance
     */
    public static JdkConfig forPort(int port) {
        return new JdkConfig(
                port,
                DEFAULT_ADMIN_USER,
                DEFAULT_ADMIN_PASS,
                Clock.systemUTC()
        );
    }

    /**
     * Creates a pure-JDK configuration using {@link #DEFAULT_PORT}, default admin
     * credentials, and a UTC system clock.
     *
     * @return default {@link JdkConfig} instance
     */
    public static JdkConfig defaults() {
        return forPort(DEFAULT_PORT);
    }
}
