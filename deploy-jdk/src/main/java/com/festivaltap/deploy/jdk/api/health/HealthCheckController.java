package com.festivaltap.deploy.jdk.api.health;

import java.util.function.BooleanSupplier;

@FunctionalInterface
public interface HealthCheckController {
    HealthStatus check();

    static HealthCheckController fromReadiness(BooleanSupplier ready) {
        return () -> ready.getAsBoolean() ? HealthStatus.up() : HealthStatus.down();
    }
}
