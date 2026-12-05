/**
 * Composition and HTTP server assembly package for the pure-JDK Festival Tap deployment.
 *
 * <p>Wires pure-JDK persistence adapters, core domain use cases, and the pure-JDK HTTP ingress
 * pipeline ({@code Ingress.using(Jdk.httpServer(port)).useCases(...)}) into a runnable
 * HTTP server assembly without AWS or cloud SDK dependencies. {@code PureJdkAppFactory} is
 * the final provider that constructs and returns the fully assembled application
 * ({@code JdkHttpAssembly}).</p>
 *
 * <h2>Components &amp; Responsibilities</h2>
 * <ul>
 *   <li>{@code AppFactory} — Factory contract defining how an application assembly is built from
 *       runtime configuration ({@code AssemblyConfig} / {@code JdkConfig}), decoupling callers
 *       from concrete wiring details.</li>
 *   <li>{@code PureJdkAppFactory} — Final provider of the fully assembled pure-JDK application:
 *       instantiates pure-JDK persistence and core domain use cases, binds them into the HTTP
 *       ingress pipeline, and returns the assembled {@code JdkHttpAssembly}.</li>
 *   <li>{@code JdkHttpAssembly} and {@code DefaultJdkHttpAssembly} — Assembled HTTP server
 *       abstraction and default implementation managing server startup, request handling, and
 *       resource cleanup.</li>
 * </ul>
 *
 * <h2>What It Produces</h2>
 * <ul>
 *   <li>A fully wired {@code JdkHttpAssembly} instance ready to be started, exercised over HTTP,
 *       and closed cleanly on shutdown.</li>
 * </ul>
 */
package com.festivaltap.deploy.jdk.app.factory;