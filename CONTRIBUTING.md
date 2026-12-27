# Contributing

## Prerequisites

- JDK 21
- IntelliJ IDEA 2025.1 or a compatible development environment
- No external services are required

## Workflow

1. Create a focused branch.
2. Add or update a regression test before changing behavior.
3. Run `.\gradlew.bat clean test verifyPlugin buildPlugin`.
4. Keep code-level and exported terminology advisory: this plugin supports review and does not certify compliance.
5. Submit a pull request explaining the user-visible behavior, compatibility implications, and validation.

The `examples` module is a live demo only. Keep it out of production source
sets, use the active development requirement links, and compile it when
changing annotation usage or scan behavior.

When a change affects requirements, reports, settings, evidence, or release
claims, update the applicable controlled package at
[`docs/assurance/README.md`](docs/assurance/README.md). Templates must remain
advisory and must not state certification, authority approval, electronic
signatures, immutable records, or target-runtime assurance.

## Tests

Pure domain logic belongs in JVM unit tests. Use IntelliJ fixtures only for PSI, indexing, inspections, persistence, or navigation behavior. Do not commit IDE state, credentials, customer evidence, absolute paths, or generated `build/` output.

## Source conventions

- Public package: `com.qvlx.requirements`
- Kotlin and Java target: 21
- Keep PSI access in read actions and off the Swing event thread.
- Treat exports and persisted state as untrusted inputs.
- Preserve backward compatibility for annotation and settings formats whenever practical.
