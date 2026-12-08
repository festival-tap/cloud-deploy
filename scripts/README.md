# `scripts/` — Deployment & Acceptance Scripts

This directory lives under `cloud-deploy/scripts/` (outside `deploy-jdk/`) and holds automation scripts for `festival-tap/cloud-deploy`.

## Core Principle

* **Runners can be tech-dependent:** Starting a server, wiring modules or dependencies, and polling readiness depend on the target runtime (for example, `JdkAppStarter` with JPMS module paths for the pure-JDK stack). Another runtime can have its own runner script in this directory.
* **cURL acceptance specs are reusable:** The `test-us-*.sh` scripts in `user-stories/acceptance-back` test HTTP behavior against `$BASE_URL` and should be reused across runtimes rather than tied to one stack. Keep them focused on HTTP assertions—server lifecycle belongs in the runner script.

## When to Run Which Script

These scripts are separate entry points for different workflows rather than a fixed chain:

* **Full pure-JDK acceptance run (`run-jdk-acceptance.sh`):** Run this directly as a single command. It builds `deploy-jdk`, starts `JdkAppStarter` on a free port, polls `${BASE_URL}/dispenser` for readiness (since `JdkTapHttpServer` routes through `\"/\"` rather than exposing `/health`), runs the `test-us-*.sh` suite against `$BASE_URL`, and stops the server on exit. Do **not** start `run-jdk-app.sh` beforehand for this flow.
* **Manual server + ad-hoc `curl` or `jdk-e2e.sh`:** First start the server with `run-jdk-app.sh` (pass `--build` if you changed code), then run your manual `curl` checks or `jdk-e2e.sh` against that running server, and stop the server when done.

## Scripts in This Directory

* **`run-jdk-app.sh`**: Starts `JdkAppStarter` on a target port (default `8080`) using JPMS `--module-path` and Maven repository JARs, with an optional `--build` flag to build/install `deploy-jdk` first.
* **`run-jdk-acceptance.sh`**: Builds `deploy-jdk`, starts `JdkAppStarter` on an available port, checks readiness via `${BASE_URL}/dispenser`, runs the reusable `test-us-*.sh` suite against `$BASE_URL`, and stops the server on exit.
* **`jdk-e2e.sh`**: End-to-end runner script for the local pure-JDK assembly.
* **`README.md`**: Documentation for this directory.

## How to Launch Everything

### 1. Make scripts executable (first time or after changes)

chmod +x /Users/alba/mydev/festival-tap/cloud-deploy/scripts/*.sh

### 2. Run Maven unit & in-process tests (`deploy-jdk`)

mvn -f /Users/alba/mydev/festival-tap/cloud-deploy/deploy-jdk/pom.xml test

### 3. Run the pure-JDK HTTP acceptance suite (`user-stories/acceptance-back`)

cd /Users/alba/mydev/festival-tap/cloud-deploy
USER_STORIES_DIR=../user-stories ./scripts/run-jdk-acceptance.sh

Currently, the runner executes the business-logic and public-access scenarios (`US-01`–`US-05`, `US-07`, `US-08`) and skips `test-us-06-07-authentication.sh` until access/auth testing is addressed separately.

### 4. Start the pure-JDK server manually for E2E or ad-hoc `curl`

cd /Users/alba/mydev/festival-tap/cloud-deploy
./scripts/run-jdk-app.sh 8080 --build

Then, in another terminal or step, run your `curl` commands or `jdk-e2e.sh` against `http://127.0.0.1:8080/api/v1`, and stop the server process when finished.

## Conventions

* Use `#!/usr/bin/env bash` with `set -euo pipefail`.
* Resolve paths relative to `BASH_SOURCE[0]` so scripts work from any working directory.
* Clean up child processes and temporary files on `EXIT`, `INT`, `TERM`, and `HUP`.