/**
 * Pure-JDK runtime deployment module for the Festival Tap backend assembly.
 *
 * <p>This JPMS module defines the standalone local/JDK execution assembly for
 * {@code festival-tap/cloud-deploy}, hosting the HTTP entry point and health
 * endpoint without pulling in AWS SDK or cloud-specific runtime dependencies.
 *
 * <h2>Architectural Boundaries</h2>
 * <ul>
 *   <li><strong>JPMS Isolation:</strong> Enforces explicit module boundaries so
 *       JDK-only runtime wiring stays separated from AWS/cloud deployment
 *       assemblies and shell automation scripts.</li>
 *   <li><strong>Acceptance Harness Integration:</strong> Built and launched by
 *       {@code scripts/run-jdk-acceptance.sh} against an ephemeral local port
 *       before executing backend acceptance tests.</li>
 * </ul>
 *
 * @since 0.1.0
 */
module com.festivaltap.deploy.jdk {

        /**
         * Standard JDK built-in HTTP server API used to expose the local backend
         * and health endpoint without external web framework dependencies.
         */
        requires jdk.httpserver;

        /**
         * Port contracts defining inbound/outbound interfaces, DTOs, and exceptions.
         */
        requires com.festivaltap.core.ports;

        /**
         * Core domain models, services, and domain exceptions.
         */
        requires com.festival.tap.core.domain;

        /**
         * Pure-JDK persistence implementations.
         */
        requires com.festivaltap.persistence.jdk;

        /**
         * API contract DTOs shared with ingress adapters.
         */
        requires com.festivaltap.contract;

        /**
         * Pure-JDK HTTP ingress adapters and request dispatchers.
         */
        requires com.festivaltap.ingress.jdk;

        /**
         * Exposes the JDK starter package containing {@code JdkAppStarter} to the
         * JVM module launcher and runtime harness.
         */
        exports com.festivaltap.deploy.jdk.app;
}