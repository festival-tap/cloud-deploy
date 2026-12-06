/**
 * Factory and runtime composition package for the pure-JDK Festival Tap deployment.
 *
 * <p>Separates application assembly—wiring persistence, core domain use cases, and
 * ingress into a cohesive set of application components—from the HTTP server runtime
 * wrapper that hosts and manages the running server lifecycle, without AWS or cloud SDK
 * dependencies.</p>
 *
 * <h2>Subpackages &amp; Responsibilities</h2>
 * <ul>
 *   <li>{@code assembley} — Application assembly contracts and factory ({@code AppAssembly},
 *       {@code AppFactory}, and {@code PureJdkAppFactory}) responsible for putting the
 *       application components together in inward dependency order.</li>
 *   <li>{@code httpserver} — HTTP server runtime abstraction and default implementation
 *       ({@code JdkHttpAssembly} and {@code DefaultJdkHttpAssembly}) managing server
 *       startup, bound port/health state, and resource cleanup around the assembled app.</li>
 * </ul>
 *
 * <h2>What It Produces</h2>
 * <ul>
 *   <li>Wired application components paired with an HTTP server lifecycle wrapper ready
 *       to be started, exercised over HTTP, and closed cleanly on shutdown.</li>
 * </ul>
 */
package com.festivaltap.deploy.jdk.app.factory;