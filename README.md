# festival-tap/cloud-deploy

---

**`festival-tap/cloud-deploy`** is the composition root, acceptance verification runner, and cloud deployment repository for the **[festival-tap](https://github.com)** platform.

It wires the hexagonal domain (`core`), boundary contracts (`ports` and `api-contract`), swappable adapters (`persistence`, `ingress`, `adapters`), and frontend (`ui`) into **three strictly isolated runtime assemblies** (`deploy-jdk`, `deploy-aws`, and `deploy-ui`), proves whole-system correctness against the external black-box acceptance suites in [`festival-tap/user-stories`](https://github.com), runs zero-cost local AWS dry-runs, and orchestrates promotion to the **AWS Always Free Tier**.

---

## Table of Contents

<details open>
<summary><strong>Overview & Assembly Architecture</strong></summary>

* [Assembly Topology & Compile-Time Isolation](#assembly-topology--compile-time-isolation)
* [Assembly Configuration Examples (4 Variations)](#assembly-configuration-examples-4-variations)
* [Entry Points & How Triggers Work (CI vs. Local)](#entry-points--how-triggers-work-ci-vs-local)
* [Repository Structure](#repository-structure)
</details>

<details open>
<summary><strong>Assemblies</strong></summary>

* [`deploy-jdk` — Pure-JDK Backend Assembly](#deploy-jdk--pure-jdk-backend-assembly)
* [`deploy-aws` — AWS Serverless Backend Assembly](#deploy-aws--aws-serverless-backend-assembly)
* [`deploy-ui` — Backend-Agnostic UI Assembly](#deploy-ui--backend-agnostic-ui-assembly)
</details>

<details open>
<summary><strong>Verification, Dry-Run & Cloud Promotion</strong></summary>

* [Dual-Assembly Acceptance Gate (`user-stories`)](#dual-assembly-acceptance-gate-user-stories)
* [Zero-Cost Dry-Run & AWS Promotion Pipeline](#zero-cost-dry-run--aws-promotion-pipeline)
* [Cloud Infrastructure, Access Control & Observability](#cloud-infrastructure-access-control--observability)
</details>

<details open>
<summary><strong>Quick Start & Operations</strong></summary>

* [Prerequisites & Artifact Authentication](#prerequisites--artifact-authentication)
* [Running Local Proof (`deploy-jdk`)](#running-local-proof-deploy-jdk)
* [Running AWS Dry-Run & Cloud Deployment (`deploy-aws`)](#running-aws-dry-run--cloud-deployment-deploy-aws)
* [Running & Wiring the Web UI (`deploy-ui`)](#running--wiring-the-web-ui-deploy-ui)
</details>

---

## Assembly Topology & Compile-Time Isolation

To guarantee zero accidental coupling between pure-Java domain execution and cloud SDK wiring, `cloud-deploy` enforces **compile-time JPMS isolation** across backend assemblies while keeping the frontend assembly backend-agnostic:

                        ┌───────────────────────────────────────┐
                        │       festival-tap/user-stories       │
                        │  acceptance-back/  & acceptance-front/│
                        └───────────┬─────────────────────┬─────┘
                         (HTTP/JSON)│                     │(Browser/DOM)
                  ┌─────────────────┴──────────┐          ▼
                  ▼                            ▼    ┌───────────┐
      ┌───────────────────────┐    ┌────────────────┴───────────┐
      │      deploy-jdk       │    │         deploy-aws         │
      │ com.festivaltap.      │    │ com.festivaltap.           │
      │      deploy.jdk       │    │      deploy.aws            │
      ├───────────────────────┤    ├────────────────────────────┤
      │ • Ingress.jdk()       │    │ • Ingress.aws()            │
      │ • core + ports        │    │ • core + ports             │
      │ • Persistence.jdk()   │    │ • Persistence.aws()        │
      │ • Adapters.jdk()      │    │ • Adapters.aws()           │
      │ (ZERO AWS SDKs)       │    │ (AWS SDK + IaC + Emulator) │
      └───────────▲───────────┘    └─────────────▲──────────────┘
                  │                              │
                  └──────────┐        ┌──────────┘
                             │ (BASE_URL)
                       ┌─────┴────────┴─────┐
                       │     deploy-ui      │
                       │ (Angular 21 Bundle │
                       │  Target-Configured)│
                       └────────────────────┘

* **Zero Cross-Stack Contamination:** `deploy-jdk` compiles and runs with **zero** AWS SDK, Lambda, or cloud adapter artifacts on its JPMS module graph or classpath—proving full-stack system correctness in pure Java as if external cloud providers do not exist.
* **Identical Behavioral Gate:** Both `deploy-jdk` and `deploy-aws` are black-box verified against the exact same pinned release of `festival-tap/user-stories` (`acceptance-back`) over HTTP/JSON.
* **Single Parameterized UI Assembly:** Rather than duplicating `deploy-jdk-ui` or `deploy-aws-ui`, a single `deploy-ui` assembly binds `BASE_URL` at runtime/hosting configuration to target `deploy-jdk`, a local AWS emulator, `deploy-aws`, or any future cloud deployment.

---

## Assembly Configuration Examples (4 Variations)

Rather than creating separate compiled backend assemblies per UI pairing or cloud provider, the four runtime variations are **concrete assembly configurations** combining the three isolated assemblies (`deploy-jdk`, `deploy-aws`, `deploy-ui`) with target environment wiring:

* **Configuration 1 — `deploy-jdk` Backend Only:** Runs `com.festivaltap.deploy.jdk` (`Ingress.jdk()` + `core` + `ports` + `Persistence.jdk()` + `Adapters.jdk()`) on a local port (`BASE_URL=http://127.0.0.1:<port>/api/v1`) with zero AWS SDKs or Docker containers, executing `user-stories/acceptance-back` to prove whole-system backend correctness in isolation.
* **Configuration 2 — `deploy-jdk` Backend + UI:** Runs the pure-JDK backend assembly alongside `deploy-ui` configured with `BASE_URL` pointing to `deploy-jdk` (`UI_URL=http://localhost:4200`), enabling local interactive use and Playwright verification (`user-stories/acceptance-front`) of `/public` (with the **0.15 L** safety auto-shutoff) and `/login` workflows.
* **Configuration 3 — `deploy-aws` Backend Only:** Runs `com.festivaltap.deploy.aws` (`Ingress.aws()` + `core` + `ports` + `Persistence.aws()` + `Adapters.aws()`) with `infra/`, first in a local AWS emulator dry-run (`Floci` / `LocalStack` / `DynamoDB Local`) and then deployed to the **AWS Always Free Tier**, executing the exact same `user-stories/acceptance-back` suite against the target `BASE_URL`.
* **Configuration 4 — `deploy-aws` Backend + UI:** Connects `deploy-ui` (served locally or from static hosting such as S3 / GitHub Pages) to the local emulator or live AWS API Gateway `BASE_URL`, running `user-stories/acceptance-front` and interactive browser checks against cloud-wired persistence, SSM-backed auth, and edge throttling.

---

## Entry Points & How Triggers Work (CI vs. Local)

There are two distinct entry points in the JDK verification flow, and acceptance runs are always triggered from outside the Java classes:

* **Acceptance Runner Entry Point (`scripts/run-jdk-acceptance.sh`):** Invoked directly from the shell or a CI job step—**not** called from Java classes or methods. It allocates an ephemeral local port, builds/packages `deploy-jdk`, starts the Java server in the background, polls `/health` until ready, exports `BASE_URL` to `${USER_STORIES_DIR}/acceptance-back`, and tears down the background process on exit via shell `trap` in `scripts/lib/common.sh`.
* **Java Server Entry Point (`JdkBackendMain.main`):** The `Main-Class` inside `com.festivaltap.deploy.jdk`. It is launched as a child process by `scripts/run-jdk-acceptance.sh` during acceptance runs, or started directly via `java` / IDE when you only want the local HTTP server running manually.
* **Triggered in CI:** Workflow jobs (such as `.github/workflows/ci.yml`) stage `festival-tap/user-stories`, export `USER_STORIES_DIR` and required environment variables, and run `./scripts/run-jdk-acceptance.sh` as a self-contained verification gate.
* **Triggered Locally:** Developers run `./scripts/run-jdk-acceptance.sh` directly in a terminal with `USER_STORIES_DIR` set to run the exact same isolated build, readiness poll, black-box suite, and automatic cleanup.

---

## Repository Structure

festival-tap/cloud-deploy/
├── pom.xml                                  # Multi-module parent (deploy-jdk + deploy-aws)
├── deploy-jdk/
│   ├── pom.xml                              # Pure-JDK, ports & core dependencies ONLY
│   └── src/main/java/
│       ├── module-info.java                 # module com.festivaltap.deploy.jdk
│       └── com/festivaltap/deploy/jdk/
│           └── JdkBackendMain.java          # Pure-JDK composition root & jdk.httpserver lifecycle
├── deploy-aws/
│   ├── pom.xml                              # AWS-wired adapters, core, ports & AWS SDK deps
│   └── src/main/java/
│       ├── module-info.java                 # module com.festivaltap.deploy.aws
│       └── com/festivaltap/deploy/aws/
│           └── AwsBackendMain.java          # AWS composition root (Lambda & local HTTP bridge)
├── deploy-ui/
│   ├── run-local-ui.sh                      # Serves Angular 21 bundle wired to target BASE_URL
│   └── deploy-static-ui.sh                  # Publishes static bundle (S3 / GitHub Pages)
├── infra/                                   # Serverless IaC templates (DynamoDB, API GW, Lambda, SQS, SFN, SSM)
├── scripts/
│   ├── run-jdk-acceptance.sh                # Starts deploy-jdk, runs acceptance-back, tears down cleanly
│   ├── run-aws-dryrun-acceptance.sh         # Starts emulator, provisions IaC, runs acceptance-back
│   └── run-ui-acceptance.sh                 # Runs acceptance-front against deploy-ui + target backend
└── .github/
└── workflows/
└── ci.yml                           # JDK proof -> AWS dry-run -> OIDC AWS & UI rollout

---

## Assemblies

### `deploy-jdk` — Pure-JDK Backend Assembly
* **JPMS Module:** `com.festivaltap.deploy.jdk`
* **Wired Components:** `Ingress.jdk()` (`jdk.httpserver` + Virtual Threads) + `core` + `ports` + `Persistence.jdk()` (`persistence-engines-core` in-memory) + `Adapters.jdk()` (system/deterministic clock, in-memory access guards)
* **Purpose:** Sub-second, zero-Docker, zero-cloud proof of whole-system backend correctness with no AWS SDK classes on its module path or classpath

### `deploy-aws` — AWS Serverless Backend Assembly
* **JPMS Module:** `com.festivaltap.deploy.aws`
* **Wired Components:** `Ingress.aws()` (API Gateway / Lambda / SQS / Step Functions handlers) + `core` + `ports` + `Persistence.aws()` (`persistence-engines-dynamodb` + AWS SDK) + `Adapters.aws()` (SSM Parameter Store auth, CloudWatch telemetry, S3 archiving)
* **Purpose:** Cloud-native serverless assembly verified first inside a local AWS emulator dry-run (`Floci` / `LocalStack` / `DynamoDB Local`) and then promoted to the **AWS Always Free Tier**

### `deploy-ui` — Backend-Agnostic UI Assembly
* **Placement & Module Scope:** Outside JPMS modules (no `module-info.java` or JVM module-path wiring), packaged and run as a standalone frontend hosting/E2E assembly directory (`deploy-ui/`) alongside the compiled Java assemblies (`deploy-jdk` and `deploy-aws`)
* **Artifact Consumed:** Compiled Angular 21 static web bundle from `festival-tap/ui`
* **Configuration Parameters:** `BASE_URL` (target backend REST API), `UI_URL` (frontend origin), `FESTIVAL_PASS` (`X-Festival-Pass`), and hosting/runtime target (`local`, `aws-s3`, `gh-pages`)
* **Purpose:** Serves and wires both `/public` (self-service bar with **0.15 L** auto-shutoff) and `/login` (admin tap & revenue dashboard) against any compliant `api-contract` backend (`deploy-jdk`, local emulator, or `deploy-aws`), and runs `user-stories/acceptance-front`

---

## Dual-Assembly Acceptance Gate (`user-stories`)

`cloud-deploy` contains **no duplicated functional test logic**. Instead, it fetches a pinned SemVer tag (`v1.0.0`, etc.) of [`festival-tap/user-stories`](https://github.com) and executes its black-box suites over HTTP/HTTPS:

| Gate Stage | Target Assembly | SUT Runtime | Executed Suite | Verification Goal |
| :--- | :--- | :--- | :--- | :--- |
| **1. Pure-JDK Proof** | `deploy-jdk` | Pure Java 24 (`jdk.httpserver`) | `acceptance-back/test-us-*.sh` | Proves domain, event sourcing, HTTP mapping, and auth rules with zero cloud stack. |
| **2. AWS Dry-Run** | `deploy-aws` | Local AWS Emulator + IaC | `acceptance-back/test-us-*.sh` | Proves DynamoDB persistence, SSM secrets, Lambda/HTTP wiring, and IaC schemas locally. |
| **3. Live Cloud Check** | `deploy-aws` | AWS Always Free Tier | `acceptance-back/test-us-*.sh` | Smoke-verifies the live HTTPS API Gateway endpoint post-rollout. |
| **4. End-to-End UI** | `deploy-ui` | Browser (Playwright) -> `BASE_URL` | `acceptance-front/run-frontend-tests.sh` | Verifies `/public` and `/login` user journeys against the selected backend assembly. |

---

## Zero-Cost Dry-Run & AWS Promotion Pipeline

1. **Resolve Pinned Upstream Artifacts:** Pull immutable SemVer releases of `ports`, `core`, `api-contract`, `persistence`, `ingress`, `adapters`, `ui`, and `user-stories` from GitHub Packages / Releases (kept current via **Dependabot**).
2. **Build & Prove `deploy-jdk`:** Compile `com.festivaltap.deploy.jdk` in isolation, start `JdkBackendMain` on a free port, wait for readiness, run `acceptance-back`, and terminate cleanly via shell `trap`.
3. **Dry-Run `deploy-aws` Locally:** Launch the local Docker AWS emulator (`$0/mo`), provision DynamoDB tables, SSM parameters, SQS queues, Step Functions, and Lambda/HTTP endpoints from `infra/`, and run the exact same `acceptance-back` suite.
4. **Promote to AWS Always Free Tier:** Authenticate via GitHub Actions **IAM OIDC** (no static AWS keys), apply `infra/` to AWS (guarded by a **$1.00 AWS Budgets** billing alarm), and publish the static frontend via `deploy-ui`.

---

## Cloud Infrastructure, Access Control & Observability

* **Serverless Stack (`infra/`):** Amazon API Gateway (5 req/s edge throttle), AWS Lambda (Java 24, ~150 ms cold start), Amazon DynamoDB (partitioned by `tapId`), Amazon SQS + DLQ, AWS Step Functions (auto-shutoff safety workflow), Amazon S3, and AWS SSM Parameter Store
* **Edge & Adapter Access Control:**
  * `deploy-jdk` uses permissive/in-memory `Adapters.jdk()` credentials for friction-free local testing
  * `deploy-aws` validates `X-Festival-Pass` and admin Basic/session credentials against encrypted **AWS SSM Parameter Store** parameters cached in Lambda memory
* **Zero-Port HTTPS Observability:**
  * **CloudWatch Dashboard (`CloudWatchDashboardUrl`):** Live pour rates, safety shutoffs, and Lambda latency
  * **AWS X-Ray Service Map:** End-to-end correlation (`X-Amzn-Trace-Id` / W3C `traceparent`) from API Gateway through Lambda, DynamoDB, SQS, and Step Functions
  * **Amazon SNS Alerts (`AlertsTopicArn`):** Push notifications on DLQ messages or CloudWatch alarm thresholds

---

## Prerequisites & Artifact Authentication

* **Java 24** (with JPMS support) and **Maven 3.9+**
* **Docker** (for `deploy-aws` local emulator dry-runs) and **AWS CLI v2** (for cloud rollout)
* **`curl`**, **`jq`**, **`bc`**, and **Node.js 22+ / Playwright** (for `acceptance-back` and `acceptance-front`)
* **GitHub Packages Read Access:** Configure `GITHUB_TOKEN` (with `read:packages`) in `~/.m2/settings.xml` or environment variables to resolve `com.festivaltap:*` and `com.sugarcoatlabs:*` artifacts

---

## Running Local Proof (`deploy-jdk`)

Build only the pure-JDK assembly and run the black-box backend acceptance suite against it:

# 1. Build deploy-jdk in complete isolation
mvn -pl deploy-jdk package

# 2. Start deploy-jdk, execute user-stories/acceptance-back, and clean up automatically
USER_STORIES_DIR="../user-stories" \
ADMIN_USER="admin" \
ADMIN_PASS="admax" \
./scripts/run-jdk-acceptance.sh

To keep `deploy-jdk` running interactively on `http://localhost:8080`:

PORT=8080 ADMIN_USER=admin ADMIN_PASS=admax \
java --module-path deploy-jdk/target/modules \
--module com.festivaltap.deploy.jdk/com.festivaltap.deploy.jdk.JdkBackendMain

---

## Running AWS Dry-Run & Cloud Deployment (`deploy-aws`)

### 1. Local AWS Emulator Dry-Run (`$0/mo`)

# Build deploy-aws and run acceptance-back against the local emulator stack
mvn -pl deploy-aws package

USER_STORIES_DIR="../user-stories" \
ADMIN_USER="admin" \
ADMIN_PASS="admax" \
./scripts/run-aws-dryrun-acceptance.sh

### 2. Live AWS Sandbox Rollout

# Deploy IaC stack and Lambda artifacts to AWS Always Free Tier
./scripts/deploy-aws.sh --stack-name festival-tap-sandbox --region eu-west-1

# Verify the live endpoint with the exact same acceptance-back suite
BASE_URL="https://<api-id>.execute-api.eu-west-1.amazonaws.com/api/v1" \
ADMIN_USER="admin" \
ADMIN_PASS="<ssm-admin-pass>" \
FESTIVAL_PASS="<ssm-festival-pass>" \
../user-stories/acceptance-back/run-all.sh

---

## Running & Wiring the Web UI (`deploy-ui`)

Point `deploy-ui` at whichever backend assembly (`deploy-jdk`, local emulator, or `deploy-aws`) you want to drive:

# Wire UI locally against deploy-jdk (or swap BASE_URL to deploy-aws)
BASE_URL="http://localhost:8080/api/v1" \
UI_PORT=4200 \
./deploy-ui/run-local-ui.sh

# Run Playwright black-box UI acceptance tests against the wired UI
UI_URL="http://localhost:4200" \
BASE_URL="http://localhost:8080/api/v1" \
USER_STORIES_DIR="../user-stories" \
./scripts/run-ui-acceptance.sh