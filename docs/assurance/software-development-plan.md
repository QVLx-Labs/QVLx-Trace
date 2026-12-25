# Software Development Plan

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-SDP-001 |
| Revision | 0.1 |
| Status | Template/baseline plan |
| Owner | TBD |
| Approver | TBD |

## Purpose

Define a development lifecycle for changes to the QVLx plugin, annotations,
verifier, and controlled assurance package.

## Scope

This plan applies to the repository's Java/Kotlin/Gradle development tool
components and their documentation. Target-runtime software developed by users
remains outside scope.

## Roles

| Activity | Responsible | Reviewer/authority |
|---|---|---|
| Requirement/change review | Product owner [TBD] | [TBD] |
| Design/implementation | Development lead [TBD] | Independent reviewer [TBD] |
| Verification | Verification lead [TBD] | [TBD] |
| Quality and configuration | QA/CM [TBD] | [TBD] |
| Release/applicant disposition | [TBD] | [TBD] |

## Inputs and outputs

Inputs: approved change/deviation, applicable SRS requirement, environment,
design, affected tests, and known errors. Outputs: reviewed source, tests,
updated controlled documents, CI evidence, build artifacts, and release
records.

## Lifecycle

1. **Plan:** identify requirement, claim boundary, interfaces, compatibility,
   tool-classification impact, and acceptance criteria.
2. **Develop:** implement on a focused branch; keep PSI access in read actions
   and UI work off blocking Swing paths; treat inputs as untrusted.
3. **Verify:** add/update regression tests, run the relevant project commands
   and plugin verifier, and record exact versions/exit status.
4. **Review:** perform independent review proportional to risk and check
   terminology for prohibited compliance claims.
5. **Configure:** update version, changelog, schema/release notes, checksums,
   and dependency/artifact lists.
6. **Release:** follow the release workflow and retain artifacts/evidence.
7. **Maintain:** feed issues, known errors, and deviations into the next baseline.

## Development controls

- New behavior must trace to an SRS requirement and regression test.
- Public `com.qvlx.requirements` package behavior and persisted-state compatibility
  are preserved when practical.
- Production and test JVM targets are Java 21.
- Secrets, IDE state, absolute paths, customer evidence, and `build/` output are
  not committed.
- A schema, export, CLI, or policy change requires interface and trace updates.

## Applicability and acceptance criteria

The plan applies when tailoring is approved for the project. A change is
complete when requirements/design/tests/docs are updated, relevant verification
passes, deviations are resolved or approved, review is recorded, and artifacts
are identifiable by revision.

## Limitations and records

Passing CI does not prove target correctness or qualify the tool. Records:
issue/change form, requirement trace, review, commit, CI run, test reports,
verifier output if used, artifact hash, release and audit checklists.

Evidence: [`../../CONTRIBUTING.md`](../../CONTRIBUTING.md),
[`../../build.gradle.kts`](../../build.gradle.kts), and
[`../../.github/workflows/ci.yml`](../../.github/workflows/ci.yml).

