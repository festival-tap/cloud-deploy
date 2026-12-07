package com.festivaltap.deploy.jdk.api.health;

public record HealthStatus(String status) {
    public static HealthStatus up() {
        return new HealthStatus("UP");
    }

    public static HealthStatus down() {
        return new HealthStatus("DOWN");
    }

    public String toJson() {
        return "{\"status\":\"" + status + "\"}";
    }
}
