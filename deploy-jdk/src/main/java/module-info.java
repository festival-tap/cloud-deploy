/**
 * Pure-JDK deployment module for the Festival Tap backend assembly.
 *
 * <p>Wires pure-JDK persistence adapters, core domain use cases, and the
 * pure-JDK HTTP ingress pipeline without pulling in AWS or cloud SDK
 * dependencies.</p>
 *
 * <h2>Module Boundaries</h2>
 * <ul>
 *   <li><strong>Cloud-Free Isolation:</strong> Keeps pure-JDK composition and
 *       server runtime lifecycle separate from AWS deployment assemblies.</li>
 *   <li><strong>Encapsulated Persistence:</strong> Delegates persistence wiring
 *       through {@code com.festivaltap.persistence.jdk} rather than reaching
 *       directly into lower-level persistence engines.</li>
 * </ul>
 *
 * @since 1.0.0
 */
module com.festivaltap.deploy.jdk {

        /**
         * Standard JDK HTTP server module for lightweight entrypoints.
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
         * Pure-JDK persistence module encapsulating underlying storage engines.
         */
        requires com.festivaltap.persistence.jdk;

        /**
         * API contract DTOs shared with ingress adapters.
         */
        requires com.festivaltap.contract;

        /**
         * Pure-JDK HTTP ingress adapters and server runtime components.
         */
        requires com.festivaltap.ingress.jdk;

        /**
         * Standalone pure-JDK backend entry point.
         */
        exports com.festivaltap.deploy.jdk;

        /**
         * Application entrypoints and starter utilities.
         */
        exports com.festivaltap.deploy.jdk.app;

        /**
         * Runtime and assembly configuration types.
         */
        exports com.festivaltap.deploy.jdk.app.config;

        /**
         * Application assembly contracts and pure-JDK factory wiring.
         */
        exports com.festivaltap.deploy.jdk.app.factory.assembley;

        /**
         * HTTP server lifecycle contracts and implementations.
         */
        exports com.festivaltap.deploy.jdk.app.factory.httpserver;
}