# ADR-0009: Upgrade to Java 25 LTS

- **Status:** Accepted
- **Date:** 2026-12-02
- **Supersedes:** [ADR-0004](0004-java21-spring-boot4-virtual-threads.md) for the Java runtime version

## Context
The platform's Java 21 baseline is behind the latest long-term-support release. Java 25 is the
current LTS and is supported by the platform's Spring Boot 4 stack. It also includes finalized
virtual-thread improvements, including the removal of monitor pinning in JDK 24.

## Decision
- Compile the Maven reactor for Java 25 and use Java 25 for CI, container runtime images, and local
  development.
- Continue using virtual threads and the blocking, imperative programming model.
- Retain Java 21–23 pinning experiments as historical compatibility documentation; do not run the
  pinning-specific test on JDK 24 or later.

## Consequences
- ✅ The application and deployment images use a supported LTS runtime.
- ✅ Virtual-thread monitor blocking no longer pins carrier threads.
- ❌ Java 21 is no longer a supported runtime for this project.

## Alternatives considered
- **Stay on Java 21:** preserves the old baseline but delays the move to the latest LTS and its
  virtual-thread improvements.
