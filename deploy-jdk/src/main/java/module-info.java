/**
 * Pure-JDK deployment backbone and shared assembly contract module for Festival Tap.
 *
 * <p>Serves two architectural roles within {@code festival-tap/cloud-deploy}:</p>
 * <ol>
 *   <li><strong>Target-Agnostic Composition Backbone ({@code api.*}):</strong>
 *       Defines and exports the core assembly contracts ({@code AssemblyConfig},
 *       {@code AppAssembly}, {@code AppFactory}, {@code HealthCheckController},
 *       {@code HealthStatus}, {@code AuthDecision}, {@code RouteAccessPolicy},
 *       and {@code BasicAuthFilter}) reused across deployment targets and assemblies.</li>
 *   <li><strong>Standalone Pure-JDK Runtime ({@code impl.*}):</strong>
 *       Wires pure-JDK persistence, core domain services, and {@code jdk.httpserver}
 *       ingress into a zero-cloud local executable without pulling in AWS SDKs
 *       or external runtime frameworks.</li>
 * </ol>
 *
 * <h2>Required (Imports)</h2>
 * <ul>
 *   <li>{@code jdk.httpserver}: Provides the standard JDK HTTP server for
 *       lightweight standalone health and local server entry points without
 *       external web containers.</li>
 *   <li>{@code com.festivaltap.core.ports}: Supplies inbound use-case and
 *       outbound adapter port contracts shared across domain services, persistence,
 *       and ingress layers.</li>
 *   <li>{@code com.festival.tap.core.domain}: Supplies core domain models,
 *       business rules, and domain service implementations.</li>
 *   <li>{@code com.festivaltap.persistence.jdk}: Supplies pure-JDK in-memory
 *       persistence adapters while encapsulating lower-level storage engines.</li>
 *   <li>{@code com.festivaltap.contract}: Supplies shared REST/JSON API contract
 *       DTOs consumed by HTTP ingress adapters.</li>
 *   <li>{@code com.festivaltap.ingress.jdk}: Supplies the pure-JDK HTTP ingress
 *       pipeline and {@code TapHttpServer} adapter.</li>
 * </ul>
 *
 * <h2>Exported (Public Surface vs. Encapsulation)</h2>
 * <ul>
 *   <li>{@code com.festivaltap.deploy.jdk.api.config}: Exported so downstream
 *       deployment modules (such as {@code deploy-aws}) can implement shared
 *       runtime configuration contracts ({@code AssemblyConfig}).</li>
 *   <li>{@code com.festivaltap.deploy.jdk.api.factory}: Exported so downstream
 *       deployment modules can reuse the standardized inward assembly lifecycle
 *       ({@code AppFactory} and {@code AppAssembly}).</li>
 *   <li>{@code com.festivaltap.deploy.jdk.api.health}: Exported so deployment
 *       targets can share transport-agnostic health check contracts and status
 *       models ({@code HealthCheckController}, {@code HealthStatus}).</li>
 *   <li>{@code com.festivaltap.deploy.jdk.api.security}: Exported so HTTP ingress
 *       wrappers and deployment targets can enforce route access policies and Basic
 *       authentication ({@code AuthDecision}, {@code RouteAccessPolicy},
 *       {@code BasicAuthFilter}).</li>
 *   <li>{@code com.festivaltap.deploy.jdk.impl.app}: Exported so JVM launchers,
 *       CLI scripts, and external test runners can invoke the standalone entry point
 *       ({@code JdkAppStarter}), while internal wiring packages ({@code impl.config},
 *       {@code impl.factory}) remain encapsulated.</li>
 * </ul>
 *
 * @since 1.0.0
 */
module com.festivaltap.deploy.jdk {
        requires jdk.httpserver;
        requires java.net.http;
        requires com.festivaltap.core.ports;
        requires com.festival.tap.core.domain;
        requires com.festivaltap.persistence.jdk;
        requires com.festivaltap.contract;
        requires com.festivaltap.ingress.jdk;

        exports com.festivaltap.deploy.jdk.api.config;
        exports com.festivaltap.deploy.jdk.api.factory;
        exports com.festivaltap.deploy.jdk.api.health;
        exports com.festivaltap.deploy.jdk.api.security;
        exports com.festivaltap.deploy.jdk.impl.app;
}