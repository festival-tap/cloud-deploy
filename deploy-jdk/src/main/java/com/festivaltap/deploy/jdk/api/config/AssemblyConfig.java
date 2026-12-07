package com.festivaltap.deploy.jdk.api.config;

import java.time.Clock;

/**
 * Common configuration contract shared across Festival Tap deployment targets
 * (such as pure-JDK local HTTP servers and AWS Lambda deployments).
 *
 * @since 1.0.0
 */
public interface AssemblyConfig {

    String DEFAULT_ADMIN_USER = "admin";
    String DEFAULT_ADMIN_PASS = "admax";

    /**
     * Returns the administrator username for protected operations.
     */
    String adminUser();

    /**
     * Returns the administrator password or secret for protected operations.
     */
    String adminPass();

    /**
     * Returns the clock used for time-dependent domain and session behavior.
     */
    Clock clock();
}