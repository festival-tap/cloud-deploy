/**
 * Reusable Technology Compatibility Kit (TCK) support and acceptance harness
 * executing external {@code user-stories/acceptance-back/test-us-*.sh} suites
 * against Festival Tap deployment targets.
 *
 * <h2>Origin of Acceptance Test Cases</h2>
 * <p>The executable cURL test scripts ({@code acceptance-back/test-us-*.sh})
 * originate from the external {@code festival-tap/user-stories} repository,
 * which acts as the single behavioral source of truth for HTTP/JSON
 * acceptance scenarios (such as dispenser creation, listing, tap open/close,
 * spending reports, authentication/public access, and calculation invariants).
 * Rather than duplicating or rewriting those assertions in Java, this harness
 * invokes the scripts directly so upstream specification updates flow
 * immediately into downstream verification.</p>
 *
 * <h2>Design Overview</h2>
 * <p>The harness separates target lifecycle management from script execution
 * using a TCK contract structure: a shared base/runner resolves
 * {@code user-stories/acceptance-back}, starts and tears down the target server
 * assembly (or connects to an external {@code BASE_URL}), injects runtime
 * environment variables ({@code BASE_URL}, {@code PORT}, {@code ADMIN_USER},
 * {@code ADMIN_PASS}) via {@code ProcessBuilder}, and reports script outcomes
 * through JUnit while respecting sequential state and authentication mode
 * boundaries.</p>
 *
 * <p><strong>AWS adoption note:</strong> When {@code deploy-aws} wires its HTTP
 * or emulator target lifecycle, promote the shared TCK contract and runner
 * classes into a common test module or shared test source root so
 * {@code deploy-aws} can reuse them without copying runner code or pulling in
 * {@code deploy-jdk} runtime specifics.</p>
 */
package com.festivaltap.deploy.jdk.acceptance.tck;