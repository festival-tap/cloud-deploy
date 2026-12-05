/**
 * Application composition, runtime configuration, and lifecycle orchestration package for the
 * pure-JDK Festival Tap deployment assembly ({@code deploy-jdk}).
 *
 * <p>This package bridges the detached hexagonal layers of the Festival Tap backend—inbound/outbound
 * ports, core domain use cases, pure-JDK persistence, API contract models, and pure-JDK HTTP
 * ingress—into a self-contained local runtime without AWS or cloud SDK dependencies. Local runner
 * conventions and scripts are documented in {@code scripts/README.md} alongside
 * {@code scripts/run-jdk-app.sh}.</p>
 *
 * <h2>Components &amp; Responsibilities</h2>
 * <ul>
 *   <li>{@code JdkAppStarter} — Primary JVM entry point: parses command-line arguments (such as the
 *       target HTTP port, defaulting to {@code 8080}), triggers application assembly and startup,
 *       registers a JVM shutdown hook for graceful teardown on termination signals, and keeps the
 *       main thread alive while the server runs. Launched locally via
 *       {@code scripts/run-jdk-app.sh}.</li>
 *   <li>{@code JdkBackendMain} — Secondary/alternate entry point: provides a consistent launch
 *       entrypoint delegating to the JDK application startup flow so callers and tooling can invoke
 *       the backend uniformly.</li>
 *   <li>{@code app.config} — Runtime configuration subpackage: centralizes port, environment, and
 *       assembly parameters so configuration parsing and defaults are separated from wiring and
 *       transport mechanics.</li>
 *   <li>{@code app.factory} — Composition and assembly subpackage (including
 *       {@code PureJdkAppFactory} and {@code DefaultJdkHttpAssembly}): instantiates pure-JDK
 *       persistence and core domain use cases, binds the use cases into the pure-JDK HTTP ingress
 *       pipeline ({@code Ingress.using(Jdk.httpServer(port)).useCases(...)}), and exposes/manages
 *       the running HTTP server instance.</li>
 * </ul>
 *
 * <h2>What It Produces</h2>
 * <ul>
 *   <li>A wired, started {@code TapHttpServer} / JDK application assembly listening on the
 *       configured port and handling health checks and dispenser HTTP operations.</li>
 *   <li>Deterministic startup behavior and clean shutdown/resource release (closing the HTTP server
 *       and stopping background executors) when interrupted or stopped.</li>
 * </ul>
 */
package com.festivaltap.deploy.jdk.app;