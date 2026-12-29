# ADR 0005: Docker Sandbox for Remediation Execution

Status: Accepted
Date: 2026-12

## Context

Remediation modifies real repositories. Builds and tests must run isolated from the host with
bounded time, memory, CPU, filesystem, and network access.

## Decision

Execute verification builds inside per-remediation Docker containers
(`ExecutionSandboxService`, `VerificationService`). Commands run via `docker-java` exec with
stdout/stderr capture and timeout enforcement; containers are destroyed in `finally`.

## Consequences

- `mvn clean verify` runs against the mutated workspace. `checkstyle:check` / `spotbugs:check` run only when the target project itself declares those plugins: verification gate 6 passes only if a declared plugin actually ran, and is NOT_APPLICABLE when the project declares neither (see `VerificationGateChecks`, Step 5). Do not claim the sandbox runs checkstyle/SpotBugs unconditionally.
- Verification gates (intended files, scope, diff-match, build, tests, static analysis,
  unexpected modifications) are computed from real `git diff` evidence.
- Requires Docker at runtime; CI provides it via service containers/Testcontainers.
