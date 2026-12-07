/**
 * Pure-JDK deployment backbone and composition root for Festival Tap ({@code deploy-jdk}).
 *
 * <p>Establishes a zero-cloud, compile-time-isolated JPMS module ({@code com.festivaltap.deploy.jdk})
 * that both defines the target-agnostic assembly contracts reused by cloud targets (such as
 * {@code com.festivaltap.deploy.aws}) and provides a self-contained pure-JDK HTTP runtime.</p>
 *
 * <h2>Package Structure ({@code api} vs. {@code impl})</h2>
 * <ul>
 *   <li>{@code com.festivaltap.deploy.jdk.api.config} — Exported target-agnostic configuration
 *       contract ({@code AssemblyConfig}) defining common credentials and clock abstractions.</li>
 *   <li>{@code com.festivaltap.deploy.jdk.api.factory} — Exported composition contracts
 *       ({@code AppAssembly} and {@code AppFactory}) enforcing inward assembly order
 *       (persistence &rarr; core domain &rarr; ingress) across deployment targets.</li>
 *   <li>{@code com.festivaltap.deploy.jdk.impl.config} — Pure-JDK runtime configuration
 *       ({@code JdkConfig}) binding TCP port, admin credentials, and UTC system clock.</li>
 *   <li>{@code com.festivaltap.deploy.jdk.impl.factory} — Pure-JDK assembly factory
 *       ({@code PureJdkAppFactory}) and HTTP server lifecycle wrapper
 *       ({@code JdkHttpServerLifecycle}, {@code DefaultJdkHttpServerLifecycle}) wiring
 *       {@code TapPersistence.inMemory()}, domain services, and {@code TapHttpServer}.</li>
 *   <li>{@code com.festivaltap.deploy.jdk.impl.app} — Exported JVM entry points
 *       ({@code JdkAppStarter} and {@code JdkBackendMain}) managing CLI argument resolution,
 *       shutdown hooks, and standalone server execution.</li>
 * </ul>
 *
 * <h2>How to Launch the Assembly</h2>
 *
 * <h3>1. Programmatically via {@code AppFactory}</h3>
 * <pre>{@code
 * JdkConfig config = JdkConfig.forPort(8080);
 * AppFactory<JdkConfig, JdkHttpServerLifecycle> factory = new PureJdkAppFactory(config);
 *
 * try (JdkHttpServerLifecycle assembly = factory.assemble()) {
 *     assembly.start();
 *     // Server is listening on http://localhost:8080 (assembly.isHealthy() == true)
 * }
 * }</pre>
 *
 * <h3>2. Long-Lived JVM Process via {@code JdkAppStarter}</h3>
 * <pre>{@code
 * java --module-path deploy-jdk/target/modules \
 *   --module com.festivaltap.deploy.jdk/com.festivaltap.deploy.jdk.impl.app.JdkAppStarter 8080
 * }</pre>
 *
 * <h3>3. Lightweight Standalone Health Entry Point via {@code JdkBackendMain}</h3>
 * <pre>{@code
 * java -Dserver.port=8080 \
 *   --module-path deploy-jdk/target/modules \
 *   --module com.festivaltap.deploy.jdk/com.festivaltap.deploy.jdk.impl.app.JdkBackendMain
 * }</pre>
 *
 * @since 1.0.0
 */
package com.festivaltap.deploy.jdk;