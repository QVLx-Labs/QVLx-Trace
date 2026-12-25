# Software Verification Plan / Software Test Plan

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-SVP-001 |
| Revision | 0.1 |
| Status | Template/baseline plan |
| Owner | TBD |
| Approver | TBD |

## Purpose

Plan requirement-based verification for the development tool and its evidence
interfaces.

## Scope, roles, inputs, and outputs

Scope: JVM tests for product logic, verifier tests, schema/contract checks, UI
or PSI behaviors requiring fixtures, Gradle plugin verification, and controlled
package audits. Verification lead [TBD], independent reviewer [TBD], and
applicant owner [TBD]. Inputs are the selected SRS/SDD/ICD and controlled source;
outputs are a completed [test report](test-report-template.md), trace matrix,
logs, and deviations.

## Levels and methods

| Level | Method | Minimum selection |
|---|---|---|
| Unit/domain | JUnit assertions for profiles, settings, matrix, baseline, lifecycle, filters, reports | All changed logic and affected SRS IDs |
| Integration/fixture | IntelliJ PSI/index/persistence/navigation where needed | UI/PSI integration changes; exact behavior TBC |
| Contract | Strict verifier and generated JSON round trip | Every export/schema change |
| Build compatibility | Gradle `test`, plugin `verifyPlugin`, `buildPlugin`, annotation build | Release candidate |
| Human review | Requirement/design, UI, terminology, and evidence review | Every release and claim change |

## Required test areas

- valid, missing, invalid, and alias classification states;
- current/legacy annotation recognition and quick-fix generation;
- private/test/field scan selection and deterministic stable IDs;
- matrix, unlinked, orphan, conflict, and issue priority behavior;
- filtering/navigation after sorting;
- deterministic and formula-safe CSV;
- schema-v1 deterministic JSON, filtered/full matrix relationship, removals;
- current/new/changed/removed baseline and trust behavior;
- stale/coalesced scan generations and blocked snapshot actions;
- verifier consistency, diff, CLI exit codes, and malformed input;
- absence of unsupported claims and prohibited credential/target behavior.

## Procedure and environment

1. Record source tag/commit, Gradle/JDK/IntelliJ versions, OS, and environment.
2. Run `.\gradlew.bat clean :trace-evidence-verifier:test test verifyPlugin :annotations:build buildPlugin`.
3. For intended JSON evidence, run `verifyTraceEvidence` and record stdout, exit
   code, input hashes, and policy disposition.
4. Map results to every selected SRS/TOR item; record omitted tests and rationale.
5. Review generated ZIP/JAR contents and retention destination.

The production code was not changed while creating this package; therefore the
repository test suite is not executed as part of this documentation task.

## Acceptance criteria

- No unexplained failed test or plugin-verification result.
- Every selected requirement is traced to passing evidence or an approved gap.
- Expected negative/exit-code cases are actually observed.
- The exact tested artifact is the artifact released.
- Environment, reviewer, limitations, and deviations are recorded.

## Limitations and records

Unit success is not evidence of target execution, multicore timing, cFS/rustcfs
integration, external requirement approval, or authority acceptance. Retain the
test report, command transcript, CI run ID, generated reports/hashes, review,
trace matrix, and deviations.

