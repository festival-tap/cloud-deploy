# \`com.festivaltap.deploy.jdk\` — Pure-JDK Deployment Backbone

Pure-JDK composition root and shared assembly contract module for **Festival Tap** (\`deploy-jdk\`).

This module serves two architectural roles:
1. **Target-Agnostic Composition Backbone (\`api.*\`)**: Defines and exports the core assembly contracts (\`AssemblyConfig\`, \`AppAssembly\`, and \`AppFactory\`) reused by cloud-specific targets such as \`com.festivaltap.deploy.aws\`.
2. **Standalone Pure-JDK Runtime (\`impl.*\`)**: Wires pure-JDK in-memory persistence, core domain services, and \`jdk.httpserver\` HTTP ingress into a zero-cloud local executable without pulling in AWS SDKs or external frameworks.

## Table of Contents

- [Package Topology (\`api\` vs. \`impl\`)](#package-topology-api-vs-impl)
- [Launching Locally](#launching-locally)
    - [1. Programmatic Assembly (\`AppFactory\`)](#1-programmatic-assembly-appfactory)
    - [2. Full Application Entry Point (\`JdkAppStarter\`)](#2-full-application-entry-point-jdkappstarter)
    - [3. Lightweight Standalone Health Entry Point (\`JdkBackendMain\`)](#3-lightweight-standalone-health-entry-point-jdkbackendmain)
- [Launching on GitHub Actions Runners](#launching-on-github-actions-runners)
    - [Execution Flow](#execution-flow)
    - [Example GitHub Actions Workflow](#example-github-actions-workflow)

---

## Package Topology (\`api\` vs. \`impl\`)

| Package | JPMS Visibility | Role & Contents |
| :--- | :--- | :--- |
| \`com.festivaltap.deploy.jdk.api.config\` | \`exports\` | Shared configuration contract (\`AssemblyConfig\`) defining admin credentials and clock abstractions. |
| \`com.festivaltap.deploy.jdk.api.factory\` | \`exports\` | Shared composition contracts (\`AppAssembly\`, \`AppFactory\`) enforcing inward assembly order (\`persistence\` -> \`core\` -> \`ingress\`). |
| \`com.festivaltap.deploy.jdk.impl.config\` | Encapsulated | Pure-JDK runtime configuration (\`JdkConfig\`) binding TCP port, admin credentials, and UTC clock. |
| \`com.festivaltap.deploy.jdk.impl.factory\` | Encapsulated | Pure-JDK assembly factory (\`PureJdkAppFactory\`) and HTTP server lifecycle (\`JdkHttpServerLifecycle\`, \`DefaultJdkHttpServerLifecycle\`). |
| \`com.festivaltap.deploy.jdk.impl.app\` | \`exports\` | JVM entry points (\`JdkAppStarter\`, \`JdkBackendMain\`) managing CLI arguments, shutdown hooks, and standalone execution. |

---

## Launching Locally

### 1. Programmatic Assembly (\`AppFactory\`)

```java
JdkConfig config = JdkConfig.forPort(8080);
AppFactory<JdkConfig, JdkHttpServerLifecycle> factory = new PureJdkAppFactory(config);

try (JdkHttpServerLifecycle assembly = factory.assemble()) {
assembly.start();
// Listening on http://localhost:8080 (assembly.isHealthy() == true)
}
```

### 2. Full Application Entry Point (\`JdkAppStarter\`)

```bash
java --module-path deploy-jdk/target/modules \\
--module com.festivaltap.deploy.jdk/com.festivaltap.deploy.jdk.impl.app.JdkAppStarter 8080
```

### 3. Lightweight Standalone Health Entry Point (\`JdkBackendMain\`)

```bash
java -Dserver.port=8080 \\
--module-path deploy-jdk/target/modules \\
--module com.festivaltap.deploy.jdk/com.festivaltap.deploy.jdk.impl.app.JdkBackendMain
```

---

## Launching on GitHub Actions Runners

Because \`deploy-jdk\` depends only on standard JDK modules and pure-JDK Festival Tap artifacts, it runs directly on standard GitHub-hosted Linux runners (\`ubuntu-latest\`) with no Docker containers, no cloud emulators, and no AWS credentials.

### Execution Flow

1. **Checkout & Setup**: Check out \`cloud-deploy\` alongside \`festival-tap/user-stories\` and configure Java with Maven dependency caching.
2. **Build**: Package \`deploy-jdk\` using \`GITHUB_TOKEN\` to resolve \`com.festivaltap:*\` and \`com.sugarcoatlabs:*\` artifacts from GitHub Packages.
3. **Acceptance Gate (\`./scripts/run-jdk-acceptance.sh\`)**:
    - Selects a free local TCP port on \`127.0.0.1\`.
    - Starts \`JdkAppStarter\` in the background and polls \`/health\` until ready.
    - Runs \`\${USER_STORIES_DIR}/acceptance-back\` over HTTP/JSON.
    - Terminates the background JVM process via an exit \`trap\` when finished or when a step fails.

### Example GitHub Actions Workflow

```yaml
jobs:
jdk-acceptance:
runs-on: ubuntu-latest
steps:
- uses: actions/checkout@v4
- uses: actions/checkout@v4
with:
repository: festival-tap/user-stories
path: user-stories
- uses: actions/setup-java@v4
with:
distribution: temurin
java-version: \"24\"
cache: maven
- name: Build deploy-jdk
env:
GITHUB_TOKEN: \${{ secrets.GITHUB_TOKEN }}
run: mvn -pl deploy-jdk package
- name: Run JDK acceptance suite
env:
USER_STORIES_DIR: \${{ github.workspace }}/user-stories
ADMIN_USER: admin
ADMIN_PASS: admax
run: ./scripts/run-jdk-acceptance.sh
```